//go:build !windows

package main

import (
	"fmt"
	"os"
	"os/signal"
)

func showFatal(msg string) {
	fmt.Fprintln(os.Stderr, msg)
}

func runUI(info appInfo) {
	fmt.Println(connectionText(info))
	fmt.Println("Press Ctrl+C to stop.")
	ch := make(chan os.Signal, 1)
	signal.Notify(ch, os.Interrupt)
	<-ch
}
