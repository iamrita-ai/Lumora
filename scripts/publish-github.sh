#!/usr/bin/env bash
# Publish Lumora to a new PUBLIC GitHub repository.
# Usage:
#   GITHUB_TOKEN=ghp_xxx ./scripts/publish-github.sh [repo-name] [git-username]
set -euo pipefail

TOKEN="${GITHUB_TOKEN:?Set GITHUB_TOKEN to a classic PAT with the 'repo' scope}"
REPO="${1:-Lumora}"
OWNER="${2:-}"

API="https://api.github.com"

# 1. Identify the authenticated account
LOGIN=$(curl -fsS -H "Authorization: token $TOKEN" "$API/user" | grep -o '"login"[^,]*' | head -1 | cut -d'"' -f4)
[ -n "$OWNER" ] || OWNER="$LOGIN"
echo "→ Account: $LOGIN  Repository: $OWNER/$REPO"

# 2. Create the public repository
HTTP=$(curl -sS -o /tmp/gh_repo.json -w '%{http_code}' -X POST \
  -H "Authorization: token $TOKEN" \
  -H "Accept: application/vnd.github+json" \
  "$API/user/repos" \
  -d "{\"name\":\"$REPO\",\"description\":\"Lumora — See Beyond the Frame. Intelligent photography app: frame coach, honest 100× zoom, camera profiles, film lab.\",\"private\":false,\"has_issues\":true,\"has_wiki\":false}")
case "$HTTP" in
  201) echo "✓ Created public repository";;
  422) echo "• Repository already exists — pushing to it";;
  *) echo "✗ Repo creation failed (HTTP $HTTP):"; cat /tmp/gh_repo.json; exit 1;;
esac

# 3. Push every branch/tag
cd "$(dirname "$0")/.."
git remote remove origin 2>/dev/null || true
git remote add origin "https://x-access-token:$TOKEN@github.com/$OWNER/$REPO.git"
git push -u origin main --tags

# 4. Create a GitHub Release with the APK asset
TAG="v1.0.0"
REL_HTTP=$(curl -sS -o /tmp/gh_rel.json -w '%{http_code}' -X POST \
  -H "Authorization: token $TOKEN" -H "Accept: application/vnd.github+json" \
  "$API/repos/$OWNER/$REPO/releases" \
  -d "{\"tag_name\":\"$TAG\",\"target_commitish\":\"main\",\"name\":\"Lumora 1.0.0\",\"body\":\"Signed release APK of Lumora 1.0.0 — See Beyond the Frame.\\n\\n- Frame Coach on-device composition guidance\\n- Honest zoom up to the device limit (never labelled optical past native)\\n- lumora.config v1 profiles, EXIF extraction, validated partial LMC XML bridge\\n- Film Lab, Library and 12 lessons\",\"draft\":false,\"prerelease\":false}")
if [ "$REL_HTTP" = "201" ]; then
  UPLOAD=$(grep -o '"upload_url": *"[^"]*' /tmp/gh_rel.json | cut -d'"' -f4 | cut -d'{' -f1)
  curl -sS -X POST -H "Authorization: token $TOKEN" -H "Content-Type: application/vnd.android.package-archive" \
    --data-binary @"releases/Lumora-1.0.0.apk" \
    "$UPLOAD?name=Lumora-1.0.0.apk" > /dev/null
  echo "✓ Release v1.0.0 created with APK asset"
else
  echo "• Release step skipped (HTTP $REL_HTTP)"
fi

echo "✓ Done: https://github.com/$OWNER/$REPO"
