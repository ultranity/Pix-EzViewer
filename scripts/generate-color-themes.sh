#!/bin/sh
set -eu

if [ "$#" -ne 1 ]; then
    echo "Usage: $0 <material-1.14.0.aar>" >&2
    exit 2
fi

repo_root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
temporary_dir=$(mktemp -d)
trap 'rm -rf "$temporary_dir"' EXIT HUP INT TERM

unzip -p "$1" classes.jar > "$temporary_dir/material.jar"
javac -cp "$temporary_dir/material.jar" -d "$temporary_dir" "$repo_root/scripts/ColorThemeGenerator.java"
java -cp "$temporary_dir:$temporary_dir/material.jar" ColorThemeGenerator "$repo_root/app/src/main/res"
