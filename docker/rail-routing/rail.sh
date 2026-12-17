#!/bin/sh
# Prepares OpenStreetMap railway data and runs the routing server.
set -eu

PBF_DIR=/data/pbf
GRAPH_DIR=/data/graph
MERGED="$PBF_DIR/rail.osm.pbf"
BASE_URL=https://download.geofabrik.de
REGIONS="europe/poland/poland europe/czech-republic/czech-republic"

fail() {
	echo "$1" >&2
	exit 1
}

download() {
	mkdir -p "$PBF_DIR"
	for region in $REGIONS; do
		file="$PBF_DIR/${region##*/}.osm.pbf"
		url="$BASE_URL/$region-latest.osm.pbf"
		curl -fL -o "$file" "$url"
		expected=$(curl -fsSL "$url.md5" | cut -d' ' -f1)
		actual=$(md5sum "$file" | cut -d' ' -f1)
		[ "$expected" = "$actual" ] || fail "Checksum mismatch for $url, run download again."
	done
}

filter() {
	rail_files=""
	for region in $REGIONS; do
		name="$PBF_DIR/${region##*/}"
		[ -f "$name.osm.pbf" ] || fail "Missing $name.osm.pbf, run download first."
		osmium tags-filter --overwrite "$name.osm.pbf" w/railway -o "$name-rail.osm.pbf"
		rail_files="$rail_files $name-rail.osm.pbf"
	done
	# Word splitting is intended: one argument per file.
	osmium merge --overwrite $rail_files -o "$MERGED"
	for region in $REGIONS; do
		rm "$PBF_DIR/${region##*/}.osm.pbf"
	done
}

import_graph() {
	[ -f "$MERGED" ] || fail "Missing $MERGED, run download and filter first."
	# An existing graph would be loaded instead of imported again.
	rm -rf "$GRAPH_DIR"
	java -Xmx2500m -Xms50m -jar railway_routing.jar import --input "$MERGED" --output "$GRAPH_DIR" config.yml
	touch "$GRAPH_DIR/.complete"
}

serve() {
	[ -f "$GRAPH_DIR/.complete" ] || fail "No graph found. See the README: download, filter, import."
	exec java -Xmx1g -Xms50m \
		-Ddw.graphhopper.graph.location="$GRAPH_DIR" \
		-Ddw.graphhopper.datareader.file="$MERGED" \
		-jar railway_routing.jar server config.yml
}

case "${1:-serve}" in
	download) download ;;
	filter) filter ;;
	import) import_graph ;;
	serve) serve ;;
	*) fail "Usage: download | filter | import | serve" ;;
esac
