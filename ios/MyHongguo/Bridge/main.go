package main

/*
#include <stdint.h>
#include <stdlib.h>
*/
import "C"

import (
	"context"
	"encoding/json"
	"runtime/cgo"
	"sync"
	"sync/atomic"
	"time"
	"unsafe"

	"douyin/internal/hg"
)

var runtimeService struct {
	once    sync.Once
	service atomic.Pointer[service]
	err     error
}

type response struct {
	Value any    `json:"value,omitempty"`
	Error string `json:"error,omitempty"`
}

type requestContext struct {
	ctx    context.Context
	cancel context.CancelFunc
}

//export HGNewRequest
func HGNewRequest() C.uintptr_t {
	ctx, cancel := context.WithCancel(context.Background())
	return C.uintptr_t(cgo.NewHandle(requestContext{ctx, cancel}))
}

//export HGCancel
func HGCancel(token C.uintptr_t) {
	cgo.Handle(token).Value().(requestContext).cancel()
}

//export HGDeleteRequest
func HGDeleteRequest(token C.uintptr_t) {
	HGCancel(token)
	cgo.Handle(token).Delete()
}

//export HGCall
func HGCall(token C.uintptr_t, directory, input *C.char) *C.char {
	req := request{}
	if err := json.Unmarshal([]byte(C.GoString(input)), &req); err != nil {
		return encodeResponse(nil, err)
	}
	runtimeService.once.Do(func() {
		s, err := newService(C.GoString(directory))
		runtimeService.err = err
		runtimeService.service.Store(s)
	})
	if runtimeService.err != nil {
		return encodeResponse(nil, runtimeService.err)
	}
	parent := cgo.Handle(token).Value().(requestContext)
	timeout := 25 * time.Second
	if req.Action == "cloud_history" {
		timeout = 40 * time.Second
	}
	ctx, cancel := context.WithTimeout(parent.ctx, timeout)
	defer cancel()
	value, err := runtimeService.service.Load().call(ctx, req)
	return encodeResponse(value, err)
}

func encodeResponse(value any, err error) *C.char {
	result := response{Value: value}
	if err != nil {
		result = response{Error: hg.ClassifyError(err).Message}
	}
	data, err := json.Marshal(result)
	if err != nil {
		return C.CString(`{"error":"无法读取服务响应"}`)
	}
	return C.CString(string(data))
}

//export HGReleaseMedia
func HGReleaseMedia(id *C.char) {
	// Release is safe during cleanup even if initialization never completed.
	if s := runtimeService.service.Load(); s != nil && id != nil {
		s.release(C.GoString(id))
	}
}

//export HGResetMedia
func HGResetMedia() {
	if s := runtimeService.service.Load(); s != nil {
		s.resetMedia()
	}
}

//export HGCheckMediaAlive
func HGCheckMediaAlive() C.int {
	if s := runtimeService.service.Load(); s != nil {
		if !s.checkMediaAlive() {
			return 0
		}
	}
	return 1
}

//export HGMediaGeneration
func HGMediaGeneration() C.uint64_t {
	if s := runtimeService.service.Load(); s != nil {
		return C.uint64_t(s.proxy.Generation())
	}
	return 0
}

//export HGFree
func HGFree(p unsafe.Pointer) { C.free(p) }

func main() {}
