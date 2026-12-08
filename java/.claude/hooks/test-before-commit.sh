#!/usr/bin/env bash
# PreToolUse hook on Bash: before any `git commit`, run the full Java build.
# Exit 2 = block the commit; stderr is shown to Claude.

input=$(cat)
cmd=$(jq -r '.tool_input.command // empty' <<<"$input")

# Only act on git commit (also `git -C dir commit`).
grep -Eq '(^|[;&|[:space:]])git([[:space:]]+-C[[:space:]]+[^[:space:]]+)?[[:space:]]+commit' <<<"$cmd" || exit 0

JAVA_DIR="$CLAUDE_PROJECT_DIR"
if [[ ! -x "$JAVA_DIR/mvnw" ]]; then
  echo "test-before-commit: mvnw not found yet, skipping build check." >&2
  exit 0
fi

if ! out=$(cd "$JAVA_DIR" && ./mvnw -q verify 2>&1); then
  echo "BLOCKED: ./mvnw verify failed, not committing. Last lines:" >&2
  tail -n 40 <<<"$out" >&2
  exit 2
fi
exit 0
