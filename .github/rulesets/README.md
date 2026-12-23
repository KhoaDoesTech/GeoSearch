# Branch protection

The rules of `main`, `dev` and the release tags, as GitHub reads them. A repository admin imports each file once:
**Settings > Rules > Rulesets > New ruleset > Import a ruleset**.

| File | What it enforces |
| --- | --- |
| `main.json` | Only pull requests from `dev` or `hotfix/*`, all checks passed, no force push, no deletion |
| `dev.json` | Only pull requests, all checks passed, no force push, no deletion |
| `release-tags.json` | A version tag cannot be moved or deleted |

GitHub enforces rulesets in public repositories. Private ones need a paid plan; until then the hooks in `.githooks/`
stop mistakes on each machine. With a second maintainer, set the required approvals to 1 and require a review from code
owners.
