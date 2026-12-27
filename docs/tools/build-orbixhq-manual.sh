#!/usr/bin/env bash
# Rebuild the compiled OrbixHQ user manual from the per-chapter sources.
# Run after editing any docs/orbixhq-user-manual/NN-*.md chapter, then commit the
# chapters, ORBIXHQ-USER-MANUAL.md and ORBIXHQ-USER-MANUAL.docx together.
#
#   bash docs/tools/build-orbixhq-manual.sh
#
# Requires: python3 with python-docx (pip install python-docx).
set -euo pipefail
cd "$(dirname "$0")/../.."   # repo root

TITLE="OrbixHQ User Manual"
SUBTITLE="The phone app for OrbixERP: for owners, managers and shop attendants"
BODY="$(mktemp)"
trap 'rm -f "$BODY"' EXIT

python docs/tools/assemble_docs.py docs/orbixhq-user-manual docs/ORBIXHQ-USER-MANUAL.md "$BODY" "$TITLE"
python docs/tools/md2docx.py "$BODY" docs/ORBIXHQ-USER-MANUAL.docx "$TITLE" "$SUBTITLE"

echo "Rebuilt docs/ORBIXHQ-USER-MANUAL.md and docs/ORBIXHQ-USER-MANUAL.docx from docs/orbixhq-user-manual/."
