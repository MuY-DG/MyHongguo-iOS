//go:build android

// Android devices may lack updated roots in older system stores.
//go:debug x509usefallbackroots=1

// Package main builds libhgbridge.so, the Android standalone phone app's JNI
// wrapper around mobile/hgbridge.
package main

/*
#include <jni.h>
#include <stdlib.h>
#include <string.h>

static char* hg_jstring(JNIEnv* env, jstring s) {
	if (s == NULL) return strdup("");
	const char* c = (*env)->GetStringUTFChars(env, s, NULL);
	if (c == NULL) return strdup("");
	char* out = strdup(c);
	(*env)->ReleaseStringUTFChars(env, s, c);
	return out;
}

static jbyteArray hg_new_bytes(JNIEnv* env, const void* data, jsize len) {
	jbyteArray arr = (*env)->NewByteArray(env, len);
	if (arr != NULL && len > 0 && data != NULL) {
		(*env)->SetByteArrayRegion(env, arr, 0, len, (const jbyte*)data);
	}
	return arr;
}

static jbyte* hg_get_bytes(JNIEnv* env, jbyteArray arr, jsize* out_len) {
	if (arr == NULL) {
		*out_len = 0;
		return NULL;
	}
	*out_len = (*env)->GetArrayLength(env, arr);
	if (*out_len <= 0) {
		return NULL;
	}
	return (*env)->GetByteArrayElements(env, arr, NULL);
}

static void hg_release_bytes(JNIEnv* env, jbyteArray arr, jbyte* ptr) {
	if (arr != NULL && ptr != NULL) {
		(*env)->ReleaseByteArrayElements(env, arr, ptr, JNI_ABORT);
	}
}
*/
import "C"

import (
	"fmt"
	"os"
	"path/filepath"
	"runtime/debug"
	"sync"
	"unsafe"

	"douyin/mobile/hgbridge"

	_ "golang.org/x/crypto/x509roots/fallback" // Registers embedded CA bundle for Go HTTPS clients.
)

var (
	runtimeBridge hgbridge.Runtime
	tuneOnce      sync.Once
	crashOnce     sync.Once
)

func tuneRuntime() {
	tuneOnce.Do(func() {
		debug.SetGCPercent(30)
		debug.SetMemoryLimit(128 << 20)
	})
}

func setupCrashOutput(dir string) {
	if dir == "" {
		return
	}
	crashOnce.Do(func() {
		_ = os.MkdirAll(dir, 0o700)
		if f, err := os.OpenFile(filepath.Join(dir, "crash.log"), os.O_CREATE|os.O_TRUNC|os.O_WRONLY, 0o600); err == nil {
			_ = debug.SetCrashOutput(f, debug.CrashOptions{})
			_ = f.Close()
			debug.SetTraceback("all")
		}
	})
}

func goString(env *C.JNIEnv, s C.jstring) string {
	c := C.hg_jstring(env, s)
	defer C.free(unsafe.Pointer(c))
	return C.GoString(c)
}

func goBytes(env *C.JNIEnv, arr C.jbyteArray) []byte {
	var length C.jsize
	ptr := C.hg_get_bytes(env, arr, &length)
	if ptr == nil || length <= 0 {
		return nil
	}
	defer C.hg_release_bytes(env, arr, ptr)
	return C.GoBytes(unsafe.Pointer(ptr), C.int(length))
}

func javaBytes(env *C.JNIEnv, data []byte) C.jbyteArray {
	if len(data) == 0 {
		return C.hg_new_bytes(env, nil, 0)
	}
	return C.hg_new_bytes(env, unsafe.Pointer(&data[0]), C.jsize(len(data)))
}

//export Java_dev_margbug_myhongguo_bridge_NativeBridge_newRequest
func Java_dev_margbug_myhongguo_bridge_NativeBridge_newRequest(env *C.JNIEnv, this C.jobject) C.jlong {
	tuneRuntime()
	return C.jlong(runtimeBridge.NewRequest())
}

//export Java_dev_margbug_myhongguo_bridge_NativeBridge_cancel
func Java_dev_margbug_myhongguo_bridge_NativeBridge_cancel(env *C.JNIEnv, this C.jobject, token C.jlong) {
	if token > 0 {
		runtimeBridge.Cancel(uint64(token))
	}
}

//export Java_dev_margbug_myhongguo_bridge_NativeBridge_deleteRequest
func Java_dev_margbug_myhongguo_bridge_NativeBridge_deleteRequest(env *C.JNIEnv, this C.jobject, token C.jlong) {
	if token > 0 {
		runtimeBridge.DeleteRequest(uint64(token))
	}
}

//export Java_dev_margbug_myhongguo_bridge_NativeBridge_call
func Java_dev_margbug_myhongguo_bridge_NativeBridge_call(env *C.JNIEnv, this C.jobject, token C.jlong, directory C.jstring, input C.jbyteArray) C.jbyteArray {
	tuneRuntime()
	dir := goString(env, directory)
	setupCrashOutput(dir)
	reqBytes := goBytes(env, input)
	reply := safeCall(uint64(token), dir, reqBytes)
	return javaBytes(env, reply)
}

func safeCall(token uint64, dir string, reqBytes []byte) (reply []byte) {
	defer func() {
		if r := recover(); r != nil {
			reply = hgbridge.EncodeResponse(nil, fmt.Errorf("bridge panic: %v", r))
		}
	}()
	return runtimeBridge.CallJSON(token, dir, reqBytes)
}

//export Java_dev_margbug_myhongguo_bridge_NativeBridge_releaseMedia
func Java_dev_margbug_myhongguo_bridge_NativeBridge_releaseMedia(env *C.JNIEnv, this C.jobject, id C.jstring) {
	runtimeBridge.ReleaseMedia(goString(env, id))
}

//export Java_dev_margbug_myhongguo_bridge_NativeBridge_resetMedia
func Java_dev_margbug_myhongguo_bridge_NativeBridge_resetMedia(env *C.JNIEnv, this C.jobject) {
	runtimeBridge.ResetMedia()
}

//export Java_dev_margbug_myhongguo_bridge_NativeBridge_checkMediaAlive
func Java_dev_margbug_myhongguo_bridge_NativeBridge_checkMediaAlive(env *C.JNIEnv, this C.jobject) C.jboolean {
	if runtimeBridge.CheckMediaAlive() {
		return C.JNI_TRUE
	}
	return C.JNI_FALSE
}

//export Java_dev_margbug_myhongguo_bridge_NativeBridge_mediaGeneration
func Java_dev_margbug_myhongguo_bridge_NativeBridge_mediaGeneration(env *C.JNIEnv, this C.jobject) C.jlong {
	return C.jlong(runtimeBridge.MediaGeneration())
}

func main() {}
