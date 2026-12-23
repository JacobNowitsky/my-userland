#!/bin/bash
# Fetch the prebuilt ARM64 proot engine (GPL) from the Termux package repository.
set -euo pipefail
repo=https://packages.termux.dev/apt/termux-main
out="$PWD/app/src/main/jniLibs/arm64-v8a"
tmp=$(mktemp -d); mkdir -p "$out"
curl -fsSL "$repo/dists/stable/main/binary-aarch64/Packages" -o "$tmp/Packages"
for p in proot libtalloc libandroid-shmem; do
  info=$(awk -v RS= -v p="$p" '$0 ~ "(^|\n)Package: " p "\n"' "$tmp/Packages")
  file=$(sed -n 's/^Filename: //p' <<<"$info")
  sum=$(sed -n 's/^SHA256: //p' <<<"$info")
  curl -fsSL "$repo/$file" -o "$tmp/$p.deb"
  echo "$sum  $tmp/$p.deb" | sha256sum -c -
  dpkg-deb -x "$tmp/$p.deb" "$tmp/root"
done
usr="$tmp/root/data/data/com.termux/files/usr"
# Android only unpacks files named lib*.so
cp "$usr/bin/proot" "$out/libproot.so"
cp "$usr/libexec/proot/loader" "$out/libproot-loader.so"
cp -L "$usr/lib/libtalloc.so.2" "$out/libtalloc.so"
cp "$usr/lib/libandroid-shmem.so" "$out/"
patchelf --set-soname libtalloc.so "$out/libtalloc.so"
patchelf --replace-needed libtalloc.so.2 libtalloc.so "$out/libproot.so"
