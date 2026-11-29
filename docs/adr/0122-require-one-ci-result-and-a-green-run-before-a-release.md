---
status: proposed
date: 2026-11-29
decision-makers: Majid Abarghooei (owner)
---

# 0122. Require one CI result, and a green run before a release

## Context and Problem Statement

CI runs only the jobs a change can affect: its `Changed parts` job works out which, and the
others skip ([docs/ci.md](../ci.md#which-jobs-a-change-runs)). Nothing made a failing run stop
anything. The ruleset on `main` blocks deletion and non-fast-forward pushes only, and two pushes
to `main` landed while the Web job failed. Requiring the jobs themselves would not do: a required
check counts a skipped job as passed, so a run whose `Changed parts` failed, skipping every job,
would pass. A release tag was checked for its ancestry and its version, not for CI, so a tag on a
commit whose run had failed, or had not finished, would publish its images.

How can one check say whether a run passed, whichever jobs it ran, and a release refuse a commit
CI has not passed?

## Decision Drivers

- One check a ruleset can require, which passes only when the run did.
- A job the change did not need may skip without failing the run.
- A release publishes only what CI passed.
- A release costs no more runner time than CI on `main` already spends.

## Considered Options

For the check to require:

- An always-running `CI result` job that needs every other job
- Require every job, and run every job on every change
- Leave the gate to the people merging

For the release:

- Ask the GitHub API for a successful CI run of the push to `main` at the tagged commit
- Run CI again from the release workflow, as a reusable workflow
- Wait in the release workflow for the tagged commit's CI run to finish

## Decision Outcome

Chosen options: "an always-running `CI result` job", because it keeps CI's short runs and gives
a ruleset one check that means what it says; and "ask the GitHub API", because the version
commit's run on `main` is already a full one, so checking it costs a release one API call, where
running CI again would cost it a second full run and waiting would hold a runner as long.

The CI workflow's last job, `result` (named "CI result"), needs every other job and runs whatever
they did. Its check passes only when `Commit messages` and `Changed parts` succeeded and every
other job succeeded or skipped because the change did not need it: an allow-list, so a failed or
cancelled job fails it, and so would a result GitHub adds later, or no results at all. It runs on
`always()`, not on GitHub's recommended `!cancelled()`: with that, a cancelled run would skip the
job, and a ruleset counts a skipped check as passed.

The release workflow's first job asks the GitHub API, with its own token and `actions: read`,
whether CI has a successful run of the push to `main` at the tagged commit, and stops the release
on anything but a clear yes. A pull request's run does not count: it tested the pull request's
merge with its base, and only the jobs its diff needed. The version commit's run is always a full
one, since its files need every job between them, where a later commit's run may test only what
that commit changed, so the release steps say to tag the version commit once its run is green; a
tag pushed sooner fails that job and is released by running the workflow again.

Both checks run in bash with pipefail (`shell: bash`), as their tests run them.

Requiring `CI result` and a pull request on `main`, and adding a ruleset for `v*` tags, are
repository settings, and the owner's to make.

### Consequences

- Good, because a ruleset can require one check that fails whenever the run did, whatever jobs
  the change needed.
- Good, because a release of the version commit publishes only what a full CI run passed.
- Neutral, because the result job adds a few seconds to every run.
- Bad, because a tag pushed before CI finishes fails, and its release must be run again.
- Bad, because the release checks the tagged commit's own run, not that it is the version commit:
  a tag on a later commit passes with that commit's run, which may have tested only what it
  changed. The release steps say to tag the version commit itself.
- Bad, because a pull request's run that a newer commit cancels shows `CI result` failed, not
  cancelled, on the older commit.

### Confirmation

`CiWorkflowTests` holds the CI workflow to it: the result job, named "CI result", needs every other
job and runs on `always()`; its check reads each result from the `needs` context and, run by bash
as a runner runs it, passes when every job succeeded or skipped, and fails on a failed or cancelled
job, a result it does not know, no results at all, or commit messages or changed parts that did not
succeed. `ReleaseWorkflowTests` runs the release's CI check against a stand-in for `gh`: it asks
for successful runs of the push to `main` at the tagged commit, goes on only on `true`, and stops on
`false`, any other answer or a failed query; the version job's token reads the checkout and CI's
runs, nothing more. The tests run only a step that says `shell: bash`, which GitHub runs as they
do. `RulesTests` holds the files a version commit changes to needing every job.

## Pros and Cons of the Options

### Require every job, and run every job on every change

- Good, because each job's own check would show red.
- Bad, because every run would take the forty-odd minutes of a full one, the cost CI's change
  rules were made to avoid, and a skipped job would still pass a requirement.

### Leave the gate to the people merging

- Good, because nothing changes.
- Bad, because it already let two failing pushes onto `main`.

### Run CI again from the release workflow, as a reusable workflow

The release workflow would call `ci.yml` (`workflow_call`) before its image jobs.

- Good, because the commit it publishes would get a full run of its own, with no race, no API call
  and no extra permission.
- Bad, because every release would first wait about 44 minutes for a second full run of a commit
  whose run on `main` already was one.

### Wait in the release workflow for the tagged commit's CI run to finish

The version job would poll the API until the run ends, up to a deadline.

- Good, because a tag pushed early would wait instead of failing.
- Bad, because the job would hold a runner for up to the length of a full run, asking the same
  question, to save a re-run by hand.

## More Information

- [ADR-0072](0072-move-the-repositorys-tooling-to-java-and-retire-the-cpython-recorders.md), the tools
  CI runs from their source.
- [ADR-0077](0077-publish-release-images-to-ghcr-and-run-them-from-compose.md), the release
  workflow.
- [docs/ci.md](../ci.md), CI's jobs and the release steps.
