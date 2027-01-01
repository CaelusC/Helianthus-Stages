#!/bin/sh
# Puts a config preset into the instance. Run it from any folder: sh mock/use.sh <preset> [house=party-uuid ...]
# It replaces config/helianthus_stages and config/helianthus_gods/houses.json, nothing else.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
config="$here/../config"
preset=${1:-}
if [ -z "$preset" ] || { [ "$preset" != solo ] && [ ! -d "$here/presets/$preset" ]; }; then
    echo "usage: use.sh <preset> [house=party-uuid ...]"
    echo "presets: solo $(ls "$here/presets" | tr '\n' ' ')"
    exit 1
fi
shift

# Check the ids first, so a typo changes nothing
script=""
for pin in "$@"; do
    id=$(printf %s "${pin#*=}" | tr 'A-F' 'a-f')
    printf %s "$id" | grep -Eq '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$' || { echo "not a full party UUID: $pin"; exit 1; }
    case "${pin%%=*}" in
        greed) n=1 ;; gluttony) n=2 ;; vanity) n=3 ;;
        *) echo "unknown house: $pin"; exit 1 ;;
    esac
    short="$n$n$n$n$n$n$n$n"
    # The placeholder is replaced only where it is followed by the rest of the UUID or by the closing quote
    script="$script;s/$short-[0-9a-f-]*\"/$id\"/;s/$short\"/$(printf %.8s "$id")\"/"
done

mkdir -p "$config/helianthus_stages" "$config/helianthus_gods"
cp "$here"/base/helianthus_stages/*.json "$config/helianthus_stages/"
cp "$here/base/helianthus_gods/houses.json" "$config/helianthus_gods/"
if [ "$preset" != solo ]; then
    (cd "$here/presets/$preset" && find . -type f) | while read -r file; do
        sed "${script#;}" "$here/presets/$preset/$file" > "$config/${file%.broken}"
    done
fi
echo "$preset is in place. Run /helianthus gate reload and /god reload, or restart."
