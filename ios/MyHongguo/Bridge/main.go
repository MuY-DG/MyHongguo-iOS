package main

/*
#include <stdint.h>
#include <stdlib.h>
*/
import "C"

import (
	"unsafe"

	"douyin/mobile/hgbridge"
)

var runtimeBridge hgbridge.Runtime

//export HGNewRequest
func HGNewRequest() C.uintptr_t {
	return C.uintptr_t(runtimeBridge.NewRequest())
}

//export HGCancel
func HGCancel(token C.uintptr_t) {
	runtimeBridge.Cancel(uint64(token))
}

//export HGDeleteRequest
func HGDeleteRequest(token C.uintptr_t) {
	runtimeBridge.DeleteRequest(uint64(token))
}

//export HGCall
func HGCall(token C.uintptr_t, directory, input *C.char) *C.char {
	reply := runtimeBridge.CallJSON(uint64(token), C.GoString(directory), []byte(C.GoString(input)))
	return C.CString(string(reply))
}

//export HGReleaseMedia
func HGReleaseMedia(id *C.char) {
	if id != nil {
		runtimeBridge.ReleaseMedia(C.GoString(id))
	}
}

//export HGResetMedia
func HGResetMedia() {
	runtimeBridge.ResetMedia()
}

//export HGCheckMediaAlive
func HGCheckMediaAlive() C.int {
	if !runtimeBridge.CheckMediaAlive() {
		return 0
	}
	return 1
}

//export HGMediaGeneration
func HGMediaGeneration() C.uint64_t {
	return C.uint64_t(runtimeBridge.MediaGeneration())
}

//export HGFree
func HGFree(p unsafe.Pointer) { C.free(p) }

func main() {}
