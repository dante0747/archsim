# Releasing

How the owner cuts a release. A release publishes two images, `ghcr.io/dante0747/archsim-app` and
`ghcr.io/dante0747/archsim-web`, for amd64 and arm64, which `docker compose up` and the public
server kit run ([ADR-0077](adr/0077-publish-release-images-to-ghcr-and-run-them-from-compose.md)).

ArchSim's version (`version` in `gradle.properties`) moves with every release. The engine's
version moves only when results change, in the pull request that changes them
([ADR-0076](adr/0076-version-archsim-apart-from-its-engine.md)).

## Steps

1. **One version commit.** Set `version` in `gradle.properties`, run
   `npm version <version> --no-git-tag-version` in `apps/web`, set both images' tags in
   `docker-compose.yml` and `deploy/compose.yaml`, and move the changelog's `[Unreleased]` entries
   under the new version. The web app's and archsim-app's tests fail until all of these agree.
2. **Tag it once CI is green.** When that commit is on main and its CI run there has passed, tag
   that commit `v<version>` and push the tag. `.github/workflows/release.yml` refuses a tag pushed
   before the run is green; run the workflow again once it is.
3. **First release only:** make both packages public on GitHub (the package's page > Package
   settings > Change visibility). GHCR makes new packages private.
4. **Publish a GitHub release** for the tag once the images are out. With the repository variable
   `DEMO_ENABLED` set, `.github/workflows/deploy-demo.yml` then moves the public demo to it over
   SSH, unless it is a pre-release
   ([upgrading a public server](deployment.md#10-upgrade-to-a-new-release)).

The website deploys on every push to main that changes it, not on a release ([website](website.md)).

## What the release workflow checks

Before it builds anything, `release.yml` checks that:

- the tag is on main;
- CI passed on the tagged commit when it was pushed to main
  ([ADR-0122](adr/0122-require-one-ci-result-and-a-green-run-before-a-release.md));
- the tag names the version in `gradle.properties`, and `docker-compose.yml` and
  `deploy/compose.yaml` run both images at that version (archsim-tools' `CheckRelease`).

It then pushes the images tagged with the version and, unless it is a pre-release, `latest`. Its
jobs use their own token and no other secret.
