# Contributing

Bug reports, ideas and pull requests are welcome. For a larger change, open an issue first.

## Set up

JDK 21 and Node.js 22.12 or newer.

```bash
git clone https://github.com/KhoaDoesTech/GeoSearch.git
cd GeoSearch
git switch dev
git config core.hooksPath .githooks      # once per clone: stops commits and pushes that would be refused later
./start.sh                               # Windows: powershell -ExecutionPolicy Bypass -File start.ps1
```

The page and the API are then on <http://localhost:8080>. No settings are needed, and
[`backend/.env.example`](backend/.env.example) lists the ones there are. The server starts without places: load
`backend/import/samples/places-basic.xlsx` on the page.

The start script can also run the server without the page, or with a PostgreSQL that has sample places. See
[its options](docs/src/installation-guide.md#start-script).

While you change the page, run `npm run dev` in [`frontend`](frontend/README.md) beside the server. It shows every change at
once on <http://localhost:5173>.

To run `GeoSearchApplication` in an IDE, set its working directory to `backend`: `.env`, `import`, `config` and `data` are
read from there.

## Branches

| Branch | Holds | Changes through |
| --- | --- | --- |
| `main` | What is released, or ready to be | A pull request from `dev` or `hotfix/*`, as a merge commit |
| `dev` | The next version | A pull request from a work branch |
| `feature/*`, `fix/*`, `docs/*`, `chore/*` | One piece of work, starts from `dev` | Your commits |
| `hotfix/*` | An urgent repair of a release, starts from `main` | Your commits. Afterwards merge `main` back into `dev` |

Nobody commits or pushes to `main` and `dev` directly. The hooks in `.githooks/` refuse it on your machine, the
[rulesets](.github/rulesets/README.md) on GitHub.

## A change, step by step

1. `git switch dev && git pull`, then `git switch -c feature/<short-name>`.
2. Make small commits with messages in the form of [Conventional Commits](https://www.conventionalcommits.org):
   `type(scope): what changes`, with the types feat, fix, perf, refactor, docs, test, build, ci and chore.
3. Run the checks, on Windows in Git Bash:

   ```bash
   (cd backend && ./mvnw verify)                    # tests of the server
   (cd frontend && npm test && npm run build)       # tests, type check and build of the page
   (cd docs/build && npm ci && npm run build)       # the PDF, when docs/src changed
   ```

4. When users notice the change, add a line under `## Unreleased` at the top of `CHANGELOG.md`. Add this heading when it is
   missing.
5. Push the branch and open a pull request against `dev`. If you may not push to this repository, push to a
   [fork](https://github.com/KhoaDoesTech/GeoSearch/fork) of yours. It is merged when all checks pass.

## Rules for the code

- Packages of the server and folders of the page are by feature, then by layer. `ArchitectureTest` checks the server.
- Code, comments and documents are in English, the visible text of the page in Vietnamese.
- Comments say why, not what. Prefer a clear name.
- New behaviour comes with a test. Tests never call VietMap: use `VietmapStub`.
- A new setting needs a default that works without it, a line in `backend/.env.example`, or in `docker/.env.example` when
  only Docker uses it, and its explanation in `docs/src/configuration-reference.md`.
- For changes of the search, run the [load tests](load-tests/README.md) before and after.
- Never commit keys, `.env` files or real customer data. The places in samples and documents are made up. Tests can also
  name well-known public ones.
- The administrative units in `backend/src/main/resources/vietnam-admin/` are an unmodified copy of
  [their source](https://github.com/vietmap-company/vietnam_administrative_address), with its `LICENSE`. To update them,
  copy the new files over, then change `frontend/src/features/search/provinces.ts` until its test passes.

The chapter Architecture of the [documentation](docs/GeoSearch-Documentation.pdf) explains how searching and ranking work
and where the code is. Contributions are licensed under the [Apache License 2.0](LICENSE).

## Release

Only maintainers release, and only on purpose: the hook refuses a version tag without `RELEASE`, and the workflow waits
for the approval of the environment `release` when reviewers are set there.

1. In a branch from `dev`, move the entries of `CHANGELOG.md` from "Unreleased" to the new version, and set it as
   `revision` in `backend/pom.xml` and as `version` in `frontend/package.json`, with `npm install` for its lock file. Set
   the date in `docs/src/document.yml` and build the PDF. Merge the branch into `dev`, then `dev` into `main`.
2. Tag that commit of `main`:

   ```bash
   git switch main && git pull
   git tag -a v1.2.0 -m "GeoSearch 1.2.0"
   RELEASE=v1.2.0 git push origin v1.2.0
   ```

3. `.github/workflows/release.yml` tests it, then publishes the downloads and the Docker image. The text of the release has
   the entries of that version from `CHANGELOG.md`.

`packaging/bundle.sh 1.2.0 linux-x64` builds the download on your machine. The platform has to be the one you are on:
`linux-x64`, `linux-arm64`, `macos-arm64`, `macos-x64`, or `windows-x64` in Git Bash. `packaging/smoke-test.sh` with the
path of the download then tries it as a new user does.
