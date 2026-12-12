#!/usr/bin/env bash
# Run once from the repo root: fetches pom.xml and the Maven wrapper from start.spring.io
set -euo pipefail
tmp=$(mktemp -d)
curl -fsS https://start.spring.io/starter.zip -o "$tmp/s.zip" \
  -d type=maven-project -d language=java -d javaVersion=21 \
  -d groupId=dev.bastion -d artifactId=ledger -d name=ledger -d packageName=dev.bastion.ledger \
  -d dependencies=web,jdbc,flyway,postgresql,validation,actuator,testcontainers
unzip -q "$tmp/s.zip" -d "$tmp/p"
cp -r "$tmp/p/pom.xml" "$tmp/p/mvnw" "$tmp/p/mvnw.cmd" "$tmp/p/.mvn" services/ledger/
rm -rf "$tmp"
echo "Done."
