#!/usr/bin/env bash
set -euo pipefail

# Only GitHub main is a release channel. This helper never launches Xray.
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DATA_DIR="${G2RAY_DATA_DIR:-$ROOT/data}"
MARKER="$DATA_DIR/mobile-update-origin"
REPO_PATTERN='^[A-Za-z0-9][A-Za-z0-9-]{0,38}/G2rayXCodeLeafy$'
SHA_PATTERN='^[0-9a-f]{40}$'
export GIT_TERMINAL_PROMPT=0

fail() {
    printf '%s\n' "$1" >&2
    exit 1
}

git_here() {
    git -C "$ROOT" -c core.hooksPath=/dev/null -c submodule.recurse=false "$@"
}

git_origin() {
    local limit=$1
    shift
    local -a config=()
    if [[ -n "${GH_TOKEN:-}${GITHUB_TOKEN:-}" ]] && command -v gh >/dev/null; then
        config=(-c credential.helper= -c 'credential.https://github.com.helper=!gh auth git-credential')
    fi
    GH_PROMPT_DISABLED=1 timeout --kill-after=2 "$limit" git -C "$ROOT" \
        -c core.hooksPath=/dev/null -c submodule.recurse=false "${config[@]}" "$@"
}

origin_repo() {
    local url
    url=$(git -C "${1:-$ROOT}" config --get-all remote.origin.url) || return 1
    [[ "$url" == https://github.com/* ]] || return 1
    url=${url#https://github.com/}
    url=${url%.git}
    [[ "$url" =~ $REPO_PATTERN ]] || return 1
    printf '%s\n' "$url"
}

require_clean_main() {
    [[ "$(git_here symbolic-ref --quiet --short HEAD)" == main ]] || fail "Check out main before updating."
    local status
    status=$(git_here status --porcelain --untracked-files=normal) || fail "Cannot verify a clean checkout."
    [[ -z "$status" ]] || fail "Local changes present; update skipped."
}

require_safe_update() {
    local base=$1 target=$2 files
    git_here merge-base --is-ancestor "$base" "$target" || fail "Histories diverged; update skipped."
    files=$(git_here diff --name-only --no-renames "$base" "$target" -- \
        data logs ':(glob)configs*' ':(glob)g2ray-codespace-bundle*' \
        ':(glob).env*' ':(glob).dev.vars*' ':(glob)**/*.keystore' ':(glob)**/*.jks') ||
        fail "Cannot inspect update paths."
    [[ -z "$files" ]] || fail "Release changes protected runtime files; update skipped."
}

case "${1:-}" in
    enable)
        repo=$(origin_repo) || fail "Expected one HTTPS GitHub project origin."
        require_clean_main
        git_origin 8 ls-remote --exit-code origin refs/heads/main >/dev/null 2>&1 ||
            fail "The private origin is not readable noninteractively; check the Codespace's GitHub access."
        umask 077
        mkdir -p -- "$DATA_DIR"
        temp=$(mktemp "$DATA_DIR/mobile-update-origin.XXXXXX")
        trap 'rm -f -- "$temp"' EXIT
        printf '%s\n' "$repo" > "$temp"
        mv -- "$temp" "$MARKER"
        printf 'enabled=%s\n' "$repo"
        ;;
    disable)
        rm -f -- "$MARKER"
        printf 'disabled\n'
        ;;
    status)
        head=$(git_here rev-parse --verify HEAD) || fail "No Git revision available."
        enabled=false
        if [[ -f "$MARKER" ]] && repo=$(origin_repo) && [[ "$(cat -- "$MARKER")" == "$repo" ]]; then
            enabled=true
        fi
        printf 'checkout=%s mobile_updates=%s\n' "$head" "$enabled"
        ;;
    pull)
        [[ -f "$MARKER" ]] || exit 0
        repo=$(origin_repo) || fail "Unexpected Git origin; update skipped."
        [[ "$(cat -- "$MARKER")" == "$repo" ]] || fail "Git origin changed; re-enroll before updating."
        # Keep a panel-triggered pull and the supervisor from racing.
        exec 9>"$DATA_DIR/mobile-update.lock"
        flock -n 9 || exit 0
        require_clean_main
        before=$(git_here rev-parse --verify HEAD)
        remote_ref=$(git_origin 8 ls-remote --exit-code origin refs/heads/main)
        IFS=$'\t' read -r target ref <<< "$remote_ref"
        [[ "$target" =~ $SHA_PATTERN && "$ref" == refs/heads/main ]] || fail "Invalid remote revision."
        if [[ "$before" == "$target" ]]; then
            printf 'checkout=%s\n' "$before"
            exit 0
        fi
        git_origin 15 fetch --quiet --no-tags --no-recurse-submodules origin refs/heads/main
        [[ "$(git_here rev-parse --verify FETCH_HEAD)" == "$target" ]] || fail "Remote branch moved; retry later."
        require_safe_update "$before" "$target"
        require_clean_main
        [[ "$(git_here rev-parse --verify HEAD)" == "$before" ]] || fail "Checkout moved; update skipped."
        git_here merge --quiet --ff-only --no-overwrite-ignore "$target"
        [[ "$(git_here rev-parse --verify HEAD)" == "$target" ]] || fail "Update could not be verified."
        printf 'updated=%s\n' "$target"
        ;;
    publish)
        # The Actions workflow supplies a checkout of the configured publisher.
        expected_repo="${2:-}" expected_head="${3:-}" expected_release="${4:-}" source="${5:-}"
        [[ "$expected_head" =~ $SHA_PATTERN && "$expected_release" =~ $SHA_PATTERN ]] || fail "Invalid requested revisions."
        [[ "$(origin_repo)" == "$expected_repo" && "$expected_repo" =~ $REPO_PATTERN ]] || fail "Unexpected destination repository."
        publisher=$(cat "$ROOT/mobile-release-repo.txt")
        [[ "$publisher" =~ $REPO_PATTERN && -n "$source" && "$(origin_repo "$source")" == "$publisher" ]] ||
            fail "Unexpected release source repository."
        require_clean_main
        git_here fetch --quiet --no-tags origin refs/heads/main
        actual_head=$(git_here rev-parse --verify FETCH_HEAD)
        [[ "$actual_head" == "$expected_head" && "$(git_here rev-parse --verify HEAD)" == "$actual_head" ]] ||
            fail "Repository changed. Recheck versions before updating."
        if [[ "$source" != "$ROOT" ]]; then
            git_here -c protocol.file.allow=always fetch --quiet --no-tags "$source" refs/heads/main
        fi
        actual_release=$(git_here rev-parse --verify FETCH_HEAD)
        [[ "$actual_release" == "$expected_release" ]] || fail "Release changed. Recheck versions before updating."
        if [[ "$actual_release" != "$actual_head" ]]; then
            require_safe_update "$actual_head" "$actual_release"
            # Changing this control plane requires a reviewed desktop push.
            workflow_files=$(git_here diff --name-only --no-renames "$actual_head" "$actual_release" -- \
                .github/workflows scripts/mobile-update.sh mobile-release-repo.txt) || fail "Cannot inspect update policy."
            [[ -z "$workflow_files" ]] || fail "Update policy changed; use a reviewed desktop push."
            git_here push origin "$actual_release:refs/heads/main"
        fi
        printf 'published=%s\n' "$actual_release"
        ;;
    *)
        fail "Usage: bash scripts/mobile-update.sh {enable|disable|status|pull}"
        ;;
esac
