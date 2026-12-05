// Run this with go run from the pinned Xray-core checkout (see the asset notice).
package main

import (
	"crypto/sha256"
	"fmt"
	"log"
	"os"
	"path/filepath"
	"strings"

	"github.com/xtls/xray-core/common/geodata"
	"google.golang.org/protobuf/proto"
)

func readPinned(path, digest string, document proto.Message) {
	bytes, err := os.ReadFile(path)
	if err != nil {
		log.Fatal(err)
	}
	if fmt.Sprintf("%x", sha256.Sum256(bytes)) != digest {
		log.Fatalf("unexpected upstream digest for %s", path)
	}
	if err := proto.Unmarshal(bytes, document); err != nil {
		log.Fatal(err)
	}
}

func writeSubset(path string, document proto.Message) {
	bytes, err := (proto.MarshalOptions{Deterministic: true}).Marshal(document)
	if err != nil {
		log.Fatal(err)
	}
	if err := os.WriteFile(path, bytes, 0644); err != nil {
		log.Fatal(err)
	}
	fmt.Printf("%s %d bytes sha256=%x\n", filepath.Base(path), len(bytes), sha256.Sum256(bytes))
}

func main() {
	if len(os.Args) != 4 {
		log.Fatal("usage: go run build-routing-geodata.go geoip.dat dlc.dat output-directory")
	}
	var ip geodata.GeoIPList
	var site geodata.GeoSiteList
	readPinned(os.Args[1], "abfb82e23d03573848fd58c2504813a95ad409abec6e2b234f287a69bae54579", &ip)
	readPinned(os.Args[2], "8ea326363e981660d6cf90ea0d5554f1ed9f8fcfdbb3abee1085a8eaa910dc99", &site)
	ipSubset := new(geodata.GeoIPList)
	siteSubset := new(geodata.GeoSiteList)
	for _, key := range []string{"PRIVATE", "IR"} {
		for _, entry := range ip.GetEntry() {
			if strings.EqualFold(entry.GetCode(), key) {
				ipSubset.Entry = append(ipSubset.Entry, entry)
			}
		}
	}
	for _, key := range []string{"PRIVATE", "CATEGORY-IR", "CATEGORY-ADS-ALL"} {
		for _, entry := range site.GetEntry() {
			if strings.EqualFold(entry.GetCode(), key) {
				siteSubset.Entry = append(siteSubset.Entry, entry)
			}
		}
	}
	if len(ipSubset.Entry) != 2 || len(siteSubset.Entry) != 3 {
		log.Fatal("required IP or site groups are missing or duplicated")
	}
	out, err := filepath.Abs(os.Args[3])
	if err != nil {
		log.Fatal(err)
	}
	for _, input := range os.Args[1:3] {
		abs, err := filepath.Abs(input)
		if err != nil || filepath.Dir(abs) == out {
			log.Fatal("use an output directory separate from the upstream files")
		}
	}
	if err := os.MkdirAll(out, 0755); err != nil {
		log.Fatal(err)
	}
	writeSubset(filepath.Join(out, "geoip.dat"), ipSubset)
	writeSubset(filepath.Join(out, "geosite.dat"), siteSubset)
}
