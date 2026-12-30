#!/bin/sh
# Makes signed pin files for Seal's certificate pinning. Needs only openssl.
set -eu

usage() {
    cat >&2 <<'USAGE'
Usage:
  seal-pins.sh keygen <new-private-key.pem>
      Creates a signing key and prints its public key, for `signingKey` in the app.
      Keep the private key secret, and never put it on the pin server.

  seal-pins.sh pin <file.pem>
      Prints the pin of a certificate, private key or public key.

  seal-pins.sh sign <pins.json> <private-key.pem> > seal-pins.json
      Signs the pins, and prints the file to put on the pin server.
USAGE
    exit 2
}

fail() {
    echo "seal-pins.sh: $1" >&2
    exit 1
}

base64_line() {
    openssl base64 -A -in "$1"
}

# Prints nothing unless every step works. A failure inside a pipeline would go unnoticed, so use files instead.
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

keygen() {
    [ ! -e "$1" ] || fail "$1 already exists"
    (umask 077 && openssl ecparam -name prime256v1 -genkey -noout -out "$1")
    openssl pkey -in "$1" -pubout -outform DER -out "$work/public.der"
    base64_line "$work/public.der"
    echo
}

pin() {
    [ -f "$1" ] || fail "$1 doesn't exist"
    if grep -q "BEGIN CERTIFICATE" "$1"; then
        # LibreSSL on macOS ignores -out for the key.
        openssl x509 -in "$1" -pubkey -noout > "$work/public.pem"
        openssl pkey -pubin -in "$work/public.pem" -outform DER -out "$work/public.der"
    elif grep -q "BEGIN PUBLIC KEY" "$1"; then
        openssl pkey -pubin -in "$1" -outform DER -out "$work/public.der"
    else
        openssl pkey -in "$1" -pubout -outform DER -out "$work/public.der"
    fi
    openssl dgst -sha256 -binary -out "$work/hash" "$work/public.der"
    printf 'sha256/'
    base64_line "$work/hash"
    echo
}

sign() {
    [ -f "$1" ] || fail "$1 doesn't exist"
    openssl dgst -sha256 -sign "$2" -out "$work/signature" "$1"
    printf '{"payload":"'
    base64_line "$1"
    printf '","signature":"'
    base64_line "$work/signature"
    printf '"}\n'
}

case "${1-}" in
    keygen) [ $# -eq 2 ] || usage; keygen "$2" ;;
    pin) [ $# -eq 2 ] || usage; pin "$2" ;;
    sign) [ $# -eq 3 ] || usage; sign "$2" "$3" ;;
    *) usage ;;
esac
