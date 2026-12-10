//go:build !android

package core

func registerPlatform() {}

func reportNetwork(ifName, gateway string) {}
