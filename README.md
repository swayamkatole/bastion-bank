# Bastion Bank
A digital banking platform with money correctness enforced by the database.

![ledger-ci](https://github.com/swayamkatole/bastion-bank/actions/workflows/ledger-ci.yml/badge.svg)

## Run
    bash setup.sh                      # once
    docker compose up -d
    cd services/ledger && ./mvnw spring-boot:run

## Test
    cd services/ledger && ./mvnw verify
