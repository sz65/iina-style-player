"""IINA Style 实时语音识别服务。

客户端通过 WebSocket 发送 16kHz 单声道 PCM16 二进制帧，服务端每 2 秒增量识别一次，
返回 {"start": 秒, "end": 秒, "text": "..."}。时间戳相对于本次连接的音频流起点。
"""
from __future__ import annotations

import asyncio
import os
from dataclasses import dataclass, field

import numpy as np
from fastapi import FastAPI, WebSocket, WebSocketDisconnect

SAMPLE_RATE = 16000
BYTES_PER_SECOND = SAMPLE_RATE * 2
CHUNK_SECONDS = float(os.getenv("ASR_CHUNK_SECONDS", "2"))
OVERLAP_SECONDS = float(os.getenv("ASR_OVERLAP_SECONDS", "0.5"))
MODEL_NAME = os.getenv("WHISPER_MODEL", "small")
DEVICE = os.getenv("WHISPER_DEVICE", "auto")
COMPUTE_TYPE = os.getenv("WHISPER_COMPUTE_TYPE", "int8")

app = FastAPI(title="IINA Style ASR")
_model = None
_model_lock = asyncio.Lock()


def get_model():
    """懒加载模型，避免未使用语音识别时也占用内存。"""
    global _model
    if _model is None:
        from faster_whisper import WhisperModel

        device = DEVICE
        if device == "auto":
            try:
                import torch

                device = "cuda" if torch.cuda.is_available() else "cpu"
            except ImportError:
                device = "cpu"
        _model = WhisperModel(MODEL_NAME, device=device, compute_type=COMPUTE_TYPE)
    return _model


@dataclass
class Session:
    buffer: bytearray = field(default_factory=bytearray)
    processed_bytes: int = 0
    last_text: str = ""

    def append(self, payload: bytes) -> None:
        self.buffer.extend(payload)

    def pending_seconds(self) -> float:
        return (len(self.buffer) - self.processed_bytes) / BYTES_PER_SECOND

    def take_window(self) -> tuple[bytes, float, float]:
        """返回待识别窗口、窗口起点秒数、重叠秒数。"""
        chunk_bytes = int(CHUNK_SECONDS * BYTES_PER_SECOND)
        overlap_bytes = int(OVERLAP_SECONDS * BYTES_PER_SECOND)
        end = self.processed_bytes + chunk_bytes
        start = max(0, self.processed_bytes - overlap_bytes)
        return bytes(self.buffer[start:end]), start / BYTES_PER_SECOND, OVERLAP_SECONDS if start < self.processed_bytes else 0.0

    def advance(self) -> None:
        self.processed_bytes += int(CHUNK_SECONDS * BYTES_PER_SECOND)


async def recognize(window: bytes, offset: float, overlap: float) -> list[dict]:
    if not window:
        return []
    pcm = np.frombuffer(window, dtype=np.int16).astype(np.float32) / 32768.0
    model = get_model()

    def run():
        segments, _ = model.transcribe(
            pcm,
            beam_size=1,
            vad_filter=True,
            condition_on_previous_text=False,
        )
        return list(segments)

    segments = await asyncio.to_thread(run)
    results = []
    for segment in segments:
        start = offset + float(segment.start)
        end = offset + float(segment.end)
        # 重叠区只用于补全句首，不重复输出已经发送过的内容。
        if end <= offset + overlap:
            continue
        text = segment.text.strip()
        if text:
            results.append({"start": round(start, 3), "end": round(end, 3), "text": text})
    return results


@app.get("/health")
async def health() -> dict:
    return {"ok": True, "model": MODEL_NAME, "device": DEVICE}


@app.websocket("/ws/asr")
async def asr_socket(websocket: WebSocket) -> None:
    await websocket.accept()
    session = Session()
    lock = asyncio.Lock()
    try:
        while True:
            message = await websocket.receive()
            if message.get("type") == "websocket.disconnect":
                break
            payload = message.get("bytes")
            if payload is None:
                text = message.get("text") or ""
                if text == "ping":
                    await websocket.send_json({"type": "pong"})
                continue
            session.append(payload)
            if session.pending_seconds() < CHUNK_SECONDS:
                continue
            async with lock:
                window, offset, overlap = session.take_window()
                results = await recognize(window, offset, overlap)
                session.advance()
            for result in results:
                if result["text"] != session.last_text:
                    await websocket.send_json(result)
                    session.last_text = result["text"]
    except WebSocketDisconnect:
        pass
    except Exception as exc:  # 把模型缺失、格式错误等直接回给客户端，便于排查
        await websocket.send_json({"type": "error", "message": str(exc)})
        await websocket.close(code=1011)
