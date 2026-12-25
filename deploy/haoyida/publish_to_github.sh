#!/usr/bin/env bash
# Create a new public GitHub repository from the current HaoYiDa branch and push it.
# Usage (after installing GitHub CLI and authenticating with `gh auth login`):
#   bash deploy/haoyida/publish_to_github.sh <owner-or-org>/<repo>
set -euo pipefail

if [ "$#" -ne 1 ]; then
  echo "usage: bash deploy/haoyida/publish_to_github.sh <owner-or-org>/<repo>" >&2
  exit 2
fi
TARGET="$1"
BRANCH="$(git branch --show-current)"
if [ -z "$BRANCH" ]; then echo "not on a branch" >&2; exit 2; fi
if ! command -v gh >/dev/null 2>&1; then
  echo "GitHub CLI (gh) is required and not installed" >&2; exit 2
fi
gh auth status >/dev/null

if gh repo view "$TARGET" >/dev/null 2>&1; then
  echo "Repository $TARGET already exists; refusing to guess whether to overwrite it." >&2
  echo "Push manually after checking the remote." >&2
  exit 3
fi

# New public repository; does not add a LICENSE/README because this tree already has them.
gh repo create "$TARGET" --public --description "HaoYiDa ERP fork of jshERP: Chinese wholesale ERP, migration docs and tenant-scoped customer price/credit extensions (dev/validation stage)"
REMOTE_URL="https://github.com/${TARGET}.git"
if git remote get-url haoyida >/dev/null 2>&1; then
  git remote set-url haoyida "$REMOTE_URL"
else
  git remote add haoyida "$REMOTE_URL"
fi
git push -u haoyida "$BRANCH"
gh repo edit "$TARGET" --default-branch "$BRANCH"
echo "OPEN_SOURCE_PUSHED https://github.com/${TARGET}/tree/${BRANCH}"
