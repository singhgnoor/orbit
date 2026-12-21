#!/usr/bin/env bash
# Run before every commit: the repo is public, so only invented data goes in.
# Fails when:
#   1. a tracked file is also gitignored (it was meant to stay local);
#   2. a tracked text file holds an email address outside the allowlist;
#   3. a tracked text file holds a term from .private-terms (gitignored, one term per line,
#      case-insensitive, blank lines and lines starting with # are skipped).
set -u
cd "$(git rev-parse --show-toplevel)" || exit 2
fail=0

ignored=$(git ls-files -ci --exclude-standard)
if [ -n "$ignored" ]; then
  echo "Tracked but gitignored (git rm --cached them):"; echo "$ignored" | sed 's/^/  /'; fail=1
fi

# Emails: lowercase domain with a real-looking TLD, so Kotlin labels like this@foo.bar don't count.
email_rx='[A-Za-z0-9._%+-]+@[a-z0-9-]+(\.[a-z0-9-]+)*\.[a-z]{2,24}\b'
allow_rx='^(you@gmail\.com|[A-Za-z0-9._%+-]+@([a-z0-9-]+\.)*example\.com)$'
emails=$(git grep -I -n -o -E "$email_rx" -- . ':!scripts/check-public.sh' | while IFS= read -r hit; do
  addr=${hit##*:}
  printf '%s\n' "$addr" | grep -qE "$allow_rx" || printf '%s\n' "$hit"
done)
if [ -n "$emails" ]; then
  echo "Email addresses outside the allowlist:"; echo "$emails" | sed 's/^/  /'; fail=1
fi

if [ -f .private-terms ]; then
  while IFS= read -r term || [ -n "$term" ]; do
    term=$(printf '%s' "$term" | tr -d '\r' | sed 's/^[[:space:]]*//;s/[[:space:]]*$//')
    case "$term" in ''|'#'*) continue ;; esac
    hits=$(git grep -I -n -i -F -e "$term" -- . ':!scripts/check-public.sh' ':!.private-terms')
    if [ -n "$hits" ]; then
      echo "Private term \"$term\" found:"; echo "$hits" | sed 's/^/  /'; fail=1
    fi
  done < .private-terms
else
  echo "Note: .private-terms is missing; only emails and ignored files were checked."
fi

if [ "$fail" -eq 0 ]; then echo "check-public: OK"; fi
exit "$fail"
