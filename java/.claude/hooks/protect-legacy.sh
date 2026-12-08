#!/usr/bin/env bash
# PreToolUse hook: the original production calculator is frozen byte-for-byte.
# Blocks Edit/Write/NotebookEdit on it, and Bash commands that would modify, move or delete it.
# Exit 2 = block the tool call; stderr is shown to Claude.

LEGACY='org/ikigaidigital/TimeDepositCalculator.java'
input=$(cat)
tool=$(jq -r '.tool_name // empty' <<<"$input")

block() {
  echo "BLOCKED: $LEGACY is the frozen production calculator. Wrap it, don't change it (see CLAUDE.md)." >&2
  exit 2
}

case "$tool" in
  Edit|Write|MultiEdit|NotebookEdit)
    path=$(jq -r '.tool_input.file_path // .tool_input.notebook_path // empty' <<<"$input")
    [[ "$path" == *"$LEGACY" ]] && block
    ;;
  Bash)
    cmd=$(jq -r '.tool_input.command // empty' <<<"$input")
    if [[ "$cmd" == *"TimeDepositCalculator.java"* ]] &&
       grep -Eq '(sed[^|;&]* -i|perl[^|;&]* -i|>|tee |mv |rm |cp |git (checkout|restore|mv|rm))' <<<"$cmd"; then
      block
    fi
    ;;
esac
exit 0
