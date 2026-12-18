package main

import "testing"

func TestReleaseBeforeServiceInitializationIsSafe(t *testing.T) {
	if runtimeBridge.Initialized() {
		t.Fatal("expected an uninitialized service")
	}
	HGReleaseMedia(nil)
	if HGCheckMediaAlive() != 1 {
		t.Fatal("expected uninitialized bridge to report alive")
	}
	if HGMediaGeneration() != 0 {
		t.Fatal("expected generation 0 before init")
	}
}
