#!/usr/bin/env bash
# Tests for may-be-latest.sh: each case is "expected | tag being released | published tags".
set -u
here=$(cd "$(dirname "$0")" && pwd)
fail=0
check() {
  local want=$1 tag=$2; shift 2
  local got
  got=$(bash "$here/may-be-latest.sh" "$tag" "$@")
  if [ "$got" = "$want" ]; then echo "ok   $tag after [$*] -> $got"
  else echo "FAIL $tag after [$*]: wanted $want, got '$got'"; fail=1; fi
}
check true  v0.9.0  v0.8.0
check false v0.8.1  v0.8.0 v0.9.0
check true  v0.10.0 v0.8.0 v0.9.0
check true  v0.1.0
check true  v0.9.0  v0.8.0 v0.9.0
check true  v0.9.0  v0.8.0 v0.9.0 v0.9.0
check true  v0.9.0  v0.9.1-beta.1 v0.8.0
check false v0.9.1-beta.1 v0.8.0
check true  v1.0.0  v0.99.0 v0.9.0
check false v0.9.0  v0.10.0
check true  v0.9.1  v0.9.0 junk
exit $fail
