package main

import (
	"os"
	"testing"
)

func TestProcessAlive(t *testing.T) {
	if !processAlive(os.Getpid()) {
		t.Fatal("当前进程应判定为存活")
	}
	if processAlive(0) || processAlive(-1) {
		t.Fatal("非法 PID 应判定为不存在")
	}
	if processAlive(1 << 30) {
		t.Fatal("不存在的 PID 应判定为不存在")
	}
}
