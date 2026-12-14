# 00-env.sh -- core environment of the tlx prefix.
export HOME="${HOME:-$(dirname "$PREFIX")}"
export TMPDIR="$PREFIX/tmp"
export PATH="$PREFIX/bin"
export LD_LIBRARY_PATH="$PREFIX/lib"
if [ -f "$PREFIX/lib/liblse_compat.so" ]; then
    export LD_PRELOAD="$PREFIX/lib/liblse_compat.so:$PREFIX/lib/libtermux-exec.so"
else
    export LD_PRELOAD="$PREFIX/lib/libtermux-exec.so"
fi
export TERMUX__PREFIX="$PREFIX"
export TERMUX__ROOTFS="/"
export TERMUX_APP__DATA_DIR="$(dirname "$PREFIX")"
# Bridges set the package id for core-launched tools; derive it for direct shells.
if [ -z "${AGY_APPLICATION_ID:-}" ]; then
    _agy_pkg_dir="$(dirname "$(dirname "$PREFIX")")"
    AGY_APPLICATION_ID="$(basename "$_agy_pkg_dir")"
    unset _agy_pkg_dir
fi
export AGY_APPLICATION_ID
_agy_ca_base="$PREFIX/etc/tls/cert.pem"
_agy_ca_dir="${TMPDIR:-$PREFIX/tmp}"
_agy_ca_combined="$_agy_ca_dir/agy-ca-bundle.pem"
_agy_ca_extra="${NODE_EXTRA_CA_CERTS:-${REQUESTS_CA_BUNDLE:-}}"
_agy_ca_bundle="$_agy_ca_base"
if [ -n "$_agy_ca_extra" ] && [ -r "$_agy_ca_extra" ] && [ "$_agy_ca_extra" != "$_agy_ca_base" ] && [ "$_agy_ca_extra" != "$_agy_ca_combined" ]; then
    if [ -r "$_agy_ca_base" ]; then
        mkdir -p "$_agy_ca_dir" 2>/dev/null || true
        _agy_ca_stamp="$_agy_ca_dir/agy-ca-bundle.src"
        if [ ! -s "$_agy_ca_combined" ] || [ "$(cat "$_agy_ca_stamp" 2>/dev/null)" != "$_agy_ca_base:$_agy_ca_extra" ]; then
            if { cat "$_agy_ca_base"; printf '\n'; cat "$_agy_ca_extra"; } > "$_agy_ca_combined.tmp" 2>/dev/null; then
                mv -f "$_agy_ca_combined.tmp" "$_agy_ca_combined"
                printf '%s' "$_agy_ca_base:$_agy_ca_extra" > "$_agy_ca_stamp" 2>/dev/null || true
            else
                rm -f "$_agy_ca_combined.tmp" 2>/dev/null || true
            fi
        fi
        if [ -s "$_agy_ca_combined" ]; then
            _agy_ca_bundle="$_agy_ca_combined"
        else
            _agy_ca_bundle="$_agy_ca_extra"
        fi
    else
        _agy_ca_bundle="$_agy_ca_extra"
    fi
    export REQUESTS_CA_BUNDLE="$_agy_ca_bundle"
    export PIP_CERT="$_agy_ca_bundle"
    export AWS_CA_BUNDLE="$_agy_ca_bundle"
    export GRPC_DEFAULT_SSL_ROOTS_FILE_PATH="$_agy_ca_bundle"
    export npm_config_cafile="$_agy_ca_bundle"
fi
export SSL_CERT_FILE="$_agy_ca_bundle"
export CURL_CA_BUNDLE="$_agy_ca_bundle"
export GIT_SSL_CAINFO="$_agy_ca_bundle"
unset _agy_ca_base _agy_ca_dir _agy_ca_combined _agy_ca_extra _agy_ca_bundle _agy_ca_stamp
export GIT_CONFIG_NOSYSTEM=1
export GIT_ATTR_NOSYSTEM=1
export GIT_TEMPLATE_DIR="$PREFIX/share/git-core/templates"
export GIT_EXEC_PATH="$PREFIX/libexec/git-core"
export PAGER="less"
export OPENSSL_CONF="$PREFIX/etc/tls/openssl.cnf"
export LANG="${LANG:-C.UTF-8}"
export TZ="${TZ:-UTC}"
# CPU & toolchain compatibility: baseline ARMv8.0-A with dynamic outline atomics
export CFLAGS="-march=armv8-a -moutline-atomics ${CFLAGS:-}"
export CXXFLAGS="-march=armv8-a -moutline-atomics ${CXXFLAGS:-}"
mkdir -p "$TMPDIR" "$HOME" 2>/dev/null || true
