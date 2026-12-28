#!/usr/bin/env bash
# side: framework
# Writes the metamodel's descriptor JSON anew (metamodel.md MM7, S0-5):
# framework/src/main/resources/metamodel/descriptors.json, the plain data of
# the configured kinds (properties, relations, legacy place, type rows) that
# the docs tools read (cyrodracs_docs/docs/_ext/codefacts.py, {config-tree}).
# Run it after changing a @ConfigKind class or the kind list, then commit the
# file; the framework test DescriptorsJsonTest fails while the committed file
# differs from the registry (check, don't sync).
#
#   tools/write-descriptors.sh
set -euo pipefail
cd "$(dirname "$0")/.."
./mvnw -q test -pl framework -Dtest=DescriptorsJsonTest -Dmetamodel.write=true \
  -Dsurefire.failIfNoSpecifiedTests=false | grep -E '^Wrote ' || true
echo "Wrote framework/src/main/resources/metamodel/descriptors.json"
