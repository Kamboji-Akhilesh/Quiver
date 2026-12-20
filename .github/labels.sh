#!/bin/sh
# One-time: create the release labels in the GitHub repo (needs `gh auth login`). Safe to re-run.
gh label create "release:major" --color B60205 --description "Big or breaking change: 1.4.2 -> 2.0.0" --force
gh label create "release:minor" --color 0E8A16 --description "New feature: 1.4.2 -> 1.5.0" --force
gh label create "release:patch" --color 1D76DB --description "Bug fix or small improvement: 1.4.2 -> 1.4.3 (default)" --force
gh label create "release:none"  --color 6E7781 --description "Merge without publishing (docs, CI, refactor)" --force
