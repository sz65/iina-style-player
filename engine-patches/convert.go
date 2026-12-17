package libgopeed

import (
	"context"
	"errors"
	"os"

	"github.com/GopeedLab/gopeed/pkg/download/engine/ffmpeg"
)

// localInput adapts a host-owned media file to Gopeed's embedded FFmpeg input.
type localInput struct {
	*os.File
}

func (in *localInput) Size() int64 {
	info, err := in.Stat()
	if err != nil {
		return 0
	}
	return info.Size()
}

func (in *localInput) Seekable() bool { return true }

// ConvertToMP4 remuxes HLS output without re-encoding. The partial file is
// renamed only after FFmpeg succeeds, so a failed conversion never looks done.
func ConvertToMP4(inputPath, outputPath string) error {
	if inputPath == "" || outputPath == "" {
		return errors.New("input and output paths are required")
	}
	input, err := os.Open(inputPath)
	if err != nil {
		return err
	}
	defer input.Close()

	partialPath := outputPath + ".partial"
	output, err := os.Create(partialPath)
	if err != nil {
		return err
	}
	succeeded := false
	defer func() {
		output.Close()
		if !succeeded {
			_ = os.Remove(partialPath)
		}
	}()

	opts := ffmpeg.ConvertOptions{
		Format: "mp4",
		Video:  &ffmpeg.ConvertTrack{Codec: "copy"},
		Audio:  &ffmpeg.ConvertTrack{Codec: "copy"},
	}
	if err := ffmpeg.RunConvert(context.Background(), &localInput{input}, output, opts); err != nil {
		return err
	}
	if err := output.Sync(); err != nil {
		return err
	}
	if err := output.Close(); err != nil {
		return err
	}
	if err := os.Rename(partialPath, outputPath); err != nil {
		return err
	}
	succeeded = true
	return nil
}
