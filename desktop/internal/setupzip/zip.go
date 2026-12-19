// Package setupzip 为安装程序内置负载提供 XZ 压缩的私有 ZIP 读取能力。
package setupzip

import (
	"archive/zip"
	"io"

	"github.com/ulikunitz/xz"
)

const MethodXZ = 95

func NewReader(r io.ReaderAt, size int64) (*zip.Reader, error) {
	z, err := zip.NewReader(r, size)
	if err != nil {
		return nil, err
	}
	z.RegisterDecompressor(MethodXZ, func(r io.Reader) io.ReadCloser {
		return io.NopCloser(&decoder{src: r})
	})
	return z, nil
}

type decoder struct {
	src    io.Reader
	stream *xz.Reader
}

func (d *decoder) Read(p []byte) (int, error) {
	if d.stream == nil {
		r, err := xz.NewReader(d.src)
		if err != nil {
			return 0, err
		}
		d.stream = r
	}
	return d.stream.Read(p)
}
