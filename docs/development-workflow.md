# Engineering Workflow & GitHub Contribution Rules

## 1. Core Principles

All development must follow this workflow:

`Issue → Branch → Implementation → Pull Request → Owner Review + Green CI → Squash and Merge → main`

The following principles are mandatory:

- **Issue is the unit of work.** Every code change must be associated with an issue.
- **Branch is the unit of isolation.** Every issue is implemented in its own branch.
- **Worktree is the unit of workspace.** Every task runs in its own `git worktree` checkout (§3.4); the primary clone is never shared between concurrent tasks or agents.
- **Pull Request (PR) is the unit of review.** All changes must be reviewed before entering `main`.
- **Squash commit is the unit of delivery.** Each issue produces exactly one commit in `main`.
- **main is the source of truth.** Direct changes and direct pushes to `main` are prohibited.
- **Development is test-first (TDD).** All development goes through tests: the test for the required functionality/logic is written first and is expected to fail (red), then the functionality is implemented and the test is verified to pass (green).
- **Automation does not replace review.** Passing CI does not authorize merging without owner approval.

These rules apply to all contributors, including AI coding agents.

## 2. Issue Management

### 2.1. Mandatory Issue

Before modifying code, an issue MUST exist.

Every issue must contain:

- **Title:** concise description of the intended change.
- **Context:** why the change is needed.
- **Scope:** what is included and, where necessary, what is explicitly excluded.
- **Acceptance Criteria:** objectively verifiable conditions for completion.

Issues should describe one logically complete unit of work.

Links to repository files in the issue body MUST be absolute (`https://github.com/<owner>/<repo>/blob/main/…`): GitHub does not resolve relative paths in issue/PR descriptions (they resolve against the issue URL, not the repository root — broken links in #282, fixed 2026-11-28). If the target file is not yet on `main` (introduced by an open PR), link the PR itself or add an explicit note that the file appears in `main` after that PR merges. Relative links remain the norm inside repository markdown files (verified by the link sweep across all `.md`).

Large tasks MUST be decomposed into smaller issues when they can be implemented, reviewed, and delivered independently.

### 2.2. Iteration and Implementation Plans

For issues belonging to an implementation plan, use the step prefix in the issue title.

Format:

`W<N>-<STEP> · <description>`

Example:

`W1-3 · Implement HTTP client`

The same identifier MUST be used in the corresponding branch and referenced in the PR description or title.

### 2.3. Scope Discipline

One issue must correspond to one logical change.

The following are prohibited:

- Implementing unrelated features in the same issue.
- Fixing unrelated bugs discovered during implementation.
- Including opportunistic refactoring unrelated to the issue.
- Changing behavior outside the issue's acceptance criteria without explicit authorization.

A defect discovered in another component or unrelated area MUST be registered as a separate issue.

Do not silently expand the scope of an existing PR.

## 3. Branch Management

### 3.1. Branch Creation

Every issue MUST have its own branch.

All feature branches MUST be created from the latest `origin/main`.

The branch MUST be created in the task's own `git worktree`, not by switching the primary clone (§3.4):

```bash
git fetch origin
git worktree add -b <type>/<slug> ../storeops-<slug> origin/main
```

Do not create a branch from another feature branch.

### 3.2. Branch Naming Convention

General format:

`<type>/<slug>`

Allowed types:

- `feat` — new functionality
- `fix` — bug fix
- `refactor` — code restructuring
- `docs` — documentation
- `test` — tests
- `chore` — maintenance and tooling
- `perf` — performance improvements
- `ci` — CI/CD changes
- `build` — build system changes

Examples:

```text
feat/http-client
fix/auth-token-refresh
refactor/storage-layer
docs/api-guidelines
```

For implementation-plan issues, use:

`<type>/w<N>-<STEP>-<slug>`

Examples:

```text
feat/w1-3-http-client
fix/w2-1-token-refresh
```

### 3.3. Keeping Branches Up to Date

Before **every push** to a feature branch — not only before opening a PR — and whenever `main` advances, synchronize the feature branch with the latest `origin/main` (§7.2).

Use rebase:

```bash
git fetch origin
git rebase origin/main
```

Merge commits from `main` into feature branches are prohibited.

If rebase produces conflicts, resolve them carefully and rerun the relevant verification.

Force-push is permitted only to the contributor's own feature branch when required by rebase:

```bash
git push --force-with-lease
```

Never force-push to `main`.

### 3.4. Git Worktree Isolation

All changes MUST be developed in a dedicated `git worktree` checkout, not in the primary clone. The primary checkout is shared state: any concurrent process (another agent session, the owner's terminal) may switch its branch or reset its tree mid-task, silently destroying uncommitted work or replacing files under a running change. A per-task worktree makes the branch, the working tree and the task's verification immune to that.

Branch creation in a worktree is described in §3.1. Rules:

- One worktree per task. A branch MUST be checked out in exactly one worktree.
- Copy git-ignored local files the stack needs into the new worktree (e.g. `cp deploy/.env ../storeops-<slug>/deploy/.env`) — untracked files do not travel with the branch.
- Commit, rebase (§3.3) and run verification inside the worktree; worktree-relative paths replace paths in the primary clone.
- Parallel tasks are safe: each worktree has its own branch and tree. Combine with a per-task stand (§6.1) for full isolation (workspace + stack).
- After the PR is merged and the work is delivered, remove the worktree and the local branch:

```bash
git worktree remove ../storeops-<slug>
git branch -d <type>/<slug>
```

## 4. Commit Convention

All commits in feature branches MUST follow Conventional Commits.

Format:

`<type>(<scope>): <description>`

Allowed types:

- `feat`
- `fix`
- `chore`
- `docs`
- `test`
- `refactor`
- `perf`
- `ci`
- `build`

The scope is mandatory and identifies the affected component or subsystem.

Examples:

```text
feat(api): add HTTP client
fix(auth): handle expired access tokens
test(storage): cover transaction rollback
refactor(config): simplify configuration loading
docs(architecture): describe service boundaries
```

Commit requirements:

- Commits MUST be atomic and represent one logical change.
- Commit messages MUST describe the actual change.
- Avoid vague messages such as `update`, `fix`, `changes`, or `WIP`.
- Do not commit generated files, temporary artifacts, secrets, or unrelated modifications.
- Do not amend or rewrite commits that belong to another contributor without coordination.

The commit history inside a feature branch is intended to support development and review. It does not determine the final history of `main`.

## 5. Pull Request Requirements

### 5.1. Target Branch

All development PRs MUST target `main`.

### 5.2. PR Title

PR titles MUST follow this format:

`<type>(<scope>): <description> (#<issue-number>)`

Examples:

```text
feat(api): W1-3 HTTP client and RFC 7807 parsing (#3)
fix(auth): handle expired refresh tokens (#12)
refactor(storage): simplify repository interfaces (#18)
```

Requirements:

- Use an allowed Conventional Commit type.
- Scope is mandatory.
- Description must clearly communicate the change.
- The issue number MUST be included at the end.
- The title MUST accurately describe the final changes.

The PR title becomes the final commit title in `main`.

### 5.3. PR Description

Every PR MUST contain:

1. Issue reference using a GitHub closing keyword.
2. Summary of implemented changes.
3. Verification performed.
4. Any relevant limitations or known issues.

Minimum description template:

```markdown
## Issue

Closes #<issue-number>

## Changes

- Change 1
- Change 2

## Verification

- [x] `command` — passed
- [x] `command` — passed

## Notes

Additional context, limitations, or migration considerations.
```

For UI changes, screenshots or recordings MUST be attached when applicable.

For API or behavior changes, provide examples of the expected behavior when useful.

Repository file links in the description MUST be absolute — same rule as §2.1: GitHub does not resolve relative paths in issue/PR bodies.

### 5.4. PR Scope

A PR MUST address exactly one issue.

The following are prohibited:

- Combining multiple unrelated issues.
- Including unrelated bug fixes.
- Including unfinished functionality.
- Leaving temporary debugging code.
- Disabling tests or weakening validation to obtain a green CI result.

If implementation reveals additional work, create a separate issue and reference it in the PR.

## 6. Verification and Definition of Done

Verification MUST be completed before requesting review.

Development follows the test-first principle (§1): for every piece of required functionality/logic, the test is written before the implementation and is expected to fail (red); the implementation is then written and the test is verified to pass (green).

The contributor is responsible for running all relevant checks locally.

At minimum, run the checks applicable to the project:

- Code formatting.
- Static analysis and linting.
- Unit tests.
- Integration tests.
- Build.
- Docker image build.
- Additional project-specific validation.

The exact commands are defined by the project tooling and CI configuration.

### 6.1. Clean Local Stack for Live Verification

Live-stack verification of a task (acceptance-checklist runs against the running stack) MUST start from a clean database and initialization. The standard way is the isolated task stand — a **fresh stack on free (non-default) ports with its own compose project name**:

```bash
bash scripts/stand.sh up --fresh
# ... живые проверки задачи (URL стенда — в выводе и deploy/.env.stand) ...
bash scripts/stand.sh down
```

Scripts in git have no execute bit (`100644`) — run them via `bash`, not `./scripts/…` (issue #138).

`stand.sh up --fresh` drops the previous stand (`down -v`, only if `deploy/.env.stand` names one — the default `storeops` project is never touched by the script), creates `deploy/.env` from `.env.example` with a generated `JWT_SECRET` if it is missing (clean clone), picks **free random ports** for core/web/postgres (probe, range 20000–39999), raises the stack under its own compose project (`-p stand-XXXXXX` — own containers and volumes), writes `deploy/.env.stand` **before** waiting for readiness and `smoke.sh --quick` (so a stand that failed readiness/smoke is still removable with `stand.sh down`), then waits for core readiness and runs `smoke.sh --quick` against that stand. The stand's URLs (UI/API) are printed and stored in `deploy/.env.stand` (git-ignored). `smoke.sh` runs against the same stand via `BASE_URL` (the script prints the exact command).

Equivalent manual way (fixed default ports — acceptable for demos, the pilot VM, or when the helper is unavailable):

```bash
docker compose -f deploy/docker-compose.yml down -v
docker compose -f deploy/docker-compose.yml up -d --build
bash scripts/smoke.sh --quick
```

`down -v` removes the data volume; `up -d --build` recreates the stack and Flyway re-applies migrations and the demo seed (`V200`); `--quick` confirms the stack is alive and a seed user can log in.

Rationale and rules:

- Mutations produced by one task's verification (work-order actions, incident creation, smoke full runs) MUST NOT leak into the next task's checks: seed state at task start is identical for every task.
- Task-boundary rule: each new task recreates the stack with a clean volume before its first live check. With `stand.sh up --fresh` this holds automatically (fresh project + fresh volume + fresh ports).
- Isolation rule: stands of different tasks (and different parallel sessions/branches) do not conflict — each has its own compose project name and free ports. Two tasks may run side by side; each keeps its own stand. Full task isolation = separate worktree (§3.4) + per-task stand: workspace and stack never collide.
- Exception: fixes and follow-ups of the SAME issue within one session may reuse the running stack, provided the remaining checks do not depend on mutated data. When in doubt — recreate.
- A clean volume is also required before a final end-to-end demo run, even within a task (mutations are irreversible; e.g. an `ACCEPTED` seed order can be closed only once per volume lifetime).

### 6.2. Implementation Plan Checklist

When an issue belongs to an implementation plan, its checklist items are part of the acceptance criteria.

A task MUST NOT be considered complete while any required checklist item remains unfinished.

### 6.3. Definition of Done

An issue is complete only when:

- All acceptance criteria are satisfied.
- All planned changes are implemented.
- Relevant automated tests pass.
- New functionality/logic is implemented test-first (§1): the test was written before the implementation and failed at that point (red → green).
- Required local verification is complete.
- No unrelated modifications are included.
- PR description and issue references are correct.
- CI is green — or the §7.3 billing-quota exception applies (local verification evidence + explicit owner acknowledgment in the PR).
- Owner review is completed.
- Changes are merged into `main`.

## 7. Continuous Integration

CI is mandatory for every PR targeting `main`.

The PR MUST have all required checks completed successfully before merging.

Required CI checks:

- Automated tests.
- Application build.
- Docker build.
- `pr-guard`.

Additional checks may be introduced as the project evolves.

### 7.1. pr-guard

The `pr-guard` workflow MUST validate:

1. PR title matches the required Conventional Commit format.
2. PR title contains a valid issue-number suffix: `(#<number>)`.
3. The referenced issue exists.
4. The PR targets `main`.
5. The source branch is up to date with `origin/main`.
6. The PR description contains the required closing reference.

A branch that is behind `origin/main` MUST fail the freshness check. The contributor MUST pre-verify these checks locally before every push (§7.2).

The freshness check MUST use the latest fetched `origin/main` reference, not a stale local branch reference.

Example:

```bash
git fetch origin
git merge-base --is-ancestor origin/main HEAD
```

A non-zero exit code means the feature branch must be rebased.

The CI configuration MUST treat all required checks as merge-blocking.

### 7.2. Pre-Push Self-Check (pr-guard equivalent)

Before every push to a feature branch, the contributor MUST locally verify the checks `pr-guard` will enforce, so the first CI run of each push is expected to be green (§3.3):

1. **Branch freshness:** `git fetch origin && git merge-base --is-ancestor origin/main HEAD` — a non-zero exit code means rebase onto `origin/main` first (§3.3).
2. **Commit messages:** every commit on the branch complies with §4 (Conventional Commits, atomic).
3. **PR metadata:** if a PR exists for the branch (or is about to be created), its title matches §5.2 — `<type>(<scope>): <description> (#<issue>)` — and its description contains the required closing reference.
4. **Local verification:** the §6 checks applicable to the changed components have been run and pass.

A push that is expected to fail `pr-guard` (stale branch, malformed title, missing closing reference) wastes a full CI run. The self-check keeps every push green by construction; repeated failed runs on the same push are a workflow violation, not a CI inconvenience.

### 7.3. Billing-Quota CI Failure Exception

A CI run in which all failing jobs were **not started** due to GitHub Actions billing/quota exhaustion — every failing check-run carries the annotation *"The job was not started because recent account payments have failed or your spending limit needs to be increased"* — is an infrastructure failure, not a verification failure. In this case:

- The CI stage **MAY be skipped** for the affected PR(s); it **MUST NOT block** further development or the merge of reviewed work.
- The contributor **MUST substitute** the skipped CI with the §6 local verification for every component the affected CI jobs would have covered, and attach the results (commands + output) to the PR.
- The billing annotation **MUST be documented** in the PR description (quoted and/or linked to the check-run).
- Owner review (§8.1) remains mandatory; the owner **MUST explicitly acknowledge** in the PR that CI was skipped under this exception before the squash-merge.
- When the quota is restored, CI **SHOULD be rerun** (`gh run rerun`) on the affected refs to confirm.

This exception does **not** apply to any CI failure caused by actual test, build, lint, or check-run content failures: a red CI for real reasons remains merge-blocking (§8.2).

## 8. Review and Merge Policy

### 8.1. Mandatory Owner Review

Every PR MUST receive an explicit manual review by the repository owner before merging.

The owner reviews:

- Correctness of implementation.
- Compliance with issue scope and acceptance criteria.
- Architecture and design decisions.
- Code quality and maintainability.
- Test coverage and verification evidence.
- Potential regressions and security issues.

A green CI does not replace manual review.

If the repository is owned by a single GitHub account, self-approval is not available. In this case, the owner MUST manually inspect the PR and explicitly authorize the merge.

AI agents MUST NOT consider their own code inspection, automated review, or CI result equivalent to owner approval.

### 8.2. Merge Requirements

A PR can be merged only when all conditions are satisfied:

- All required CI checks are green — unless the §7.3 billing-quota exception applies (documented billing annotation, §6 local verification evidence, explicit owner acknowledgment in the PR).
- The branch is up to date with `main`.
- All review comments requiring changes are resolved.
- The owner has completed the manual review.
- The issue acceptance criteria are satisfied.

### 8.3. Merge Strategy

The ONLY permitted merge strategy is:

**Squash and merge**

The following strategies MUST be disabled in GitHub repository settings:

- Create a merge commit.
- Rebase and merge.

Every merged PR MUST produce exactly one commit in `main`.

This guarantees:

`1 issue = 1 PR = 1 squash commit in main`

### 8.4. Squash Commit Message

The squash commit MUST use the PR title as its commit subject.

The commit body SHOULD preserve the relevant individual commit messages from the feature branch.

Configure GitHub repository settings to use:

- Allow squash merging.
- Disable merge commits.
- Disable rebase merging.
- Default squash commit message: Pull request title and commit details.

Before completing the merge, verify the generated commit message.

The final commit subject MUST retain the exact PR title, including the issue reference.

Do not replace the PR title with an automatically generated or unrelated message.

## 9. Main Branch Protection

The `main` branch MUST be protected by GitHub repository rules or branch protection rules.

Required settings:

- Require a pull request before merging.
- Require all mandatory CI status checks.
- Require branches to be up to date before merging.
- Require conversation resolution before merging.
- Require linear history.
- Block force pushes.
- Block branch deletion.
- Restrict direct pushes to `main`.

Only the repository owner may authorize and perform merges.

If the repository has only one owner, the manual review requirement is enforced through this workflow rather than a GitHub self-approval rule.

Administrators must not routinely bypass repository protection rules.

## 10. AI Agent Responsibilities

AI coding agents MUST follow the same development workflow as human contributors.

An agent MUST:

1. Identify the relevant issue before modifying code.
2. Inspect the repository instructions and existing implementation.
3. Create or use a dedicated feature branch in its own `git worktree` (§3.4).
4. Keep changes within the issue scope.
5. Follow the commit convention.
6. Develop test-first (§1): write the failing test before implementing the functionality, then make it pass; run relevant tests and verification.
7. Prepare a PR with the required title and description.
8. Report verification results accurately.
9. Wait for owner review and authorization before merging.

An agent MUST NOT:

- Push directly to `main`.
- Merge its own PR.
- Bypass CI or repository protection.
- Modify unrelated functionality without authorization.
- Close an issue without completing its acceptance criteria.
- Claim that tests passed if they were not actually executed.
- Hide failing tests or suppress errors to make CI green.
- Automatically expand the issue scope.

When additional work is discovered, the agent MUST report it and create or propose a separate issue instead of silently including it in the current PR.

## 11. Final Workflow

The mandatory development lifecycle is:

1. Create or identify an issue.
2. Define scope and acceptance criteria.
3. Synchronize local `main` with `origin/main`.
4. Create a dedicated feature branch in its own `git worktree` (§3.4).
5. Implement the changes test-first (§1): write a failing test for the required functionality/logic (red), implement until tests pass (green), using atomic Conventional Commits.
6. Run all applicable local verification.
7. Rebase the feature branch onto the latest `origin/main`.
8. Open a PR targeting `main`.
9. Verify PR metadata and CI results.
10. Obtain explicit manual owner review.
11. Resolve review comments and rerun affected checks.
12. Squash and merge.
13. Verify that `main` contains exactly one commit for the issue.

**No step may be skipped without explicit authorization from the repository owner.**
