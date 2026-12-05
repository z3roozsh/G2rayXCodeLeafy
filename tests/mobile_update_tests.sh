#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
scratch=$(mktemp -d)
trap 'rm -rf -- "$scratch"' EXIT
export GIT_AUTHOR_NAME="Mobile Update Fixture" GIT_COMMITTER_NAME="Mobile Update Fixture"
export GIT_AUTHOR_EMAIL="mobile-fixture@example.invalid" GIT_COMMITTER_EMAIL="mobile-fixture@example.invalid"

reject() {
    if "$@" >"$scratch/output" 2>&1; then
        printf 'Expected refusal: %s\n' "$*" >&2
        exit 1
    fi
}

seed="$scratch/seed"
publisher="$scratch/publisher"
account="$scratch/account"
workspace="$scratch/workspace"
remote="$scratch/account.bare"
origin='https://github.com/account/G2rayXCodeLeafy.git'
upstream='https://github.com/publisher/G2rayXCodeLeafy.git'
repo='account/G2rayXCodeLeafy'

git init -q -b main "$seed"
mkdir "$seed/scripts"
cp "$ROOT/scripts/mobile-update.sh" "$seed/scripts/"
printf '%s\n' 'publisher/G2rayXCodeLeafy' > "$seed/mobile-release-repo.txt"
printf '%s\n' '/data/' '/configs.txt' > "$seed/.gitignore"
printf '%s\n' baseline > "$seed/server.txt"
git -C "$seed" add .
git -C "$seed" commit -qm baseline
base=$(git -C "$seed" rev-parse HEAD)
git clone -q --bare "$seed" "$remote"
git clone -q "$remote" "$account"
git clone -q "$remote" "$workspace"
git clone -q "$seed" "$publisher"
git -C "$publisher" remote set-url origin "$upstream"

for tree in "$account" "$workspace"; do
    git -C "$tree" remote set-url origin "$origin"
    git -C "$tree" config "url.$(git -C "$remote" rev-parse --absolute-git-dir).insteadOf" "$origin"
done
publish() { bash "$account/scripts/mobile-update.sh" publish "$repo" "$@"; }
receive() { bash "$workspace/scripts/mobile-update.sh" "$@"; }
remote_head() { git -C "$remote" rev-parse HEAD; }

mkdir "$workspace/data"
printf '%s\n' existing-local-fixture > "$workspace/data/config.json"
printf '%s\n' existing-local-export > "$workspace/configs.txt"
receive enable >/dev/null
[[ "$(receive status)" == "checkout=$base mobile_updates=true" ]]

printf '%s\n' reviewed-release > "$publisher/server.txt"
git -C "$publisher" commit -qam reviewed-release
release=$(git -C "$publisher" rev-parse HEAD)
reject publish "$release" "$release" "$publisher"
reject publish "$base" "$base" "$publisher"
reject publish "$base" "$release" "$workspace"
[[ "$(remote_head)" == "$base" ]]
[[ "$(publish "$base" "$release" "$publisher")" == "published=$release" ]]
[[ "$(remote_head)" == "$release" && "$(git -C "$account" rev-parse HEAD)" == "$base" ]]
printf 'PASS: exact approved revisions, source identity, and non-forced publish\n'

if command -v flock >/dev/null; then
    printf '%s\n' unsaved > "$workspace/server.txt"
    reject receive pull
    [[ "$(cat "$workspace/server.txt")" == unsaved ]]
    git -C "$workspace" restore server.txt
    git -C "$workspace" switch -qc local-edit
    reject receive pull
    git -C "$workspace" switch -q main
    git -C "$workspace" remote set-url origin "$upstream"
    reject receive pull
    git -C "$workspace" remote set-url origin "$origin"
    [[ "$(receive pull)" == "updated=$release" ]]
    [[ "$(receive status)" == "checkout=$release mobile_updates=true" ]]
    [[ "$(cat "$workspace/data/config.json")" == existing-local-fixture ]]
    [[ "$(cat "$workspace/configs.txt")" == existing-local-export ]]
    [[ "$(receive pull)" == "checkout=$release" ]]
    receive disable >/dev/null
    [[ "$(receive status)" == "checkout=$release mobile_updates=false" ]]
    printf 'PASS: clean-only, same-origin, config-preserving checkout and idempotence\n'
else
    printf 'SKIP: checkout requires the Linux flock command; publishing ran independently\n'
fi

git -C "$account" fetch -q origin refs/heads/main
git -C "$account" merge -q --ff-only FETCH_HEAD
mkdir "$publisher/data"
printf '%s\n' fake-runtime-value > "$publisher/data/config.json"
git -C "$publisher" add -f data/config.json
git -C "$publisher" commit -qm unexpected-runtime-file
reject publish "$release" "$(git -C "$publisher" rev-parse HEAD)" "$publisher"
grep -q 'protected runtime files' "$scratch/output"
[[ "$(remote_head)" == "$release" ]]

git -C "$publisher" switch -qc unrelated "$base"
printf '%s\n' incompatible > "$publisher/server.txt"
git -C "$publisher" commit -qam different-history
git -C "$publisher" branch -f main HEAD
reject publish "$release" "$(git -C "$publisher" rev-parse HEAD)" "$publisher"
grep -q 'diverged' "$scratch/output"
[[ "$(remote_head)" == "$release" ]]
printf 'PASS: protected runtime paths and diverged history fail closed\n'

(
    export G2RAY_SOURCE_ONLY=1 G2RAY_DATA_DIR="$scratch/receipt-data" G2RAY_LOG_DIR="$scratch/receipt-logs"
    source "$ROOT/g2ray.sh"
    identity=1234567890abcdef12345678
    body="g2ray-checkout-v1 $identity $release"
    comment_status=private_malformed
    run_gh() {
        case "$*" in
            "api repos/$repo --jq .private")
                if [[ "$comment_status" == public ]]; then printf 'false\n'; else printf 'true\n'; fi
                ;;
            "api repos/$repo/commits/$release/comments?per_page=100")
                case "$comment_status" in
                    private_malformed) printf '{}\n' ;;
                    already_reported) jq -nc --arg body "$body" '[{id:1,body:$body}]' ;;
                    *) printf '[]\n' ;;
                esac
                ;;
            "api -X POST repos/$repo/commits/$release/comments -f body=$body")
                printf 'posted\n' >> "$scratch/comment-posts"
                jq -nc --arg body "$body" --arg sha "$release" '{body:$body,commit_id:$sha}'
                ;;
            *) return 1 ;;
        esac
    }
    mkdir -p "$G2RAY_DATA_DIR"
    if publish_mobile_checkout_receipt "$repo" "$release" "$identity"; then exit 1; fi
    comment_status=public
    if publish_mobile_checkout_receipt "$repo" "$release" "$identity"; then exit 1; fi
    [[ ! -e "$scratch/comment-posts" ]]
    comment_status=valid
    publish_mobile_checkout_receipt "$repo" "$release" "$identity"
    [[ "$(cat "$G2RAY_DATA_DIR/mobile-update-receipt")" == "$repo $identity $release" ]]
    comment_status=already_reported
    publish_mobile_checkout_receipt "$repo" "$release" "$identity"
    [[ "$(wc -l < "$scratch/comment-posts")" -eq 1 ]]
)
printf 'PASS: receipts require a private repo, valid reply, and do not repost an existing receipt\n'
