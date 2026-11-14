Engineering Workflow & GitHub Contribution Rules
Before modifying code, an issue MUST exist.

Every issue must contain:
- Title: concise description of the intended change.
- Context: why the change is needed.
- Scope: what is included and, where necessary, what is explicitly excluded.
- Acceptance Criteria: objectively verifiable conditions for completion.
Issues should describe one logically complete unit of work.

Large tasks MUST be decomposed into smaller issues when they can be implemented, reviewed, and delivered independently.
2.2. Iteration and Implementation Plans
For issues belonging to an implementation plan, use the step prefix in the issue title.

Format:

W<N>-<STEP> · <description>

Example:

W1-3 · Implement HTTP client

The same identifier MUST be used in the corresponding branch and referenced in the PR description or title.
2.3. Scope Discipline
One issue must correspond to one logical change.

The following are prohibited:
- Implementing unrelated features in the same issue.
- Fixing unrelated bugs discovered during implementation.
- Including opportunistic refactoring unrelated to the issue.
- Changing behavior outside the issue's acceptance criteria without explicit authorization.
A defect discovered in another component or unrelated area MUST be registered as a separate issue.

Do not silently expand the scope of an existing PR.
3. Branch Management
3.1. Branch Creation
Every issue MUST have its own branch.

All feature branches MUST be created from the latest origin/main.

Before creating a branch:
git fetch origin
git switch main
git pull --ff-only origin main
Do not create a branch from another feature branch.
3.2. Branch Naming Convention
General format:

<type>/<slug>

Allowed types:
- feat — new functionality
- fix — bug fix
- refactor — code restructuring
- docs — documentation
- test — tests
- chore — maintenance and tooling
- perf — performance improvements
- ci — CI/CD changes
- build — build system changes
Examples:
feat/http-client
fix/auth-token-refresh
refactor/storage-layer
docs/api-guidelines
For implementation-plan issues, use:

<type>/w<N>-<STEP>-<slug>

Examples:
feat/w1-3-http-client
fix/w2-1-token-refresh
3.3. Keeping Branches Up to Date
Before opening a PR and whenever main advances, synchronize the feature branch with the latest origin/main.

Use rebase:
git fetch origin
git rebase origin/main
Merge commits from main into feature branches are prohibited.

If rebase produces conflicts, resolve them carefully and rerun the relevant verification.

Force-push is permitted only to the contributor's own feature branch when required by rebase:
git push --force-with-lease
Never force-push to main.
4. Commit Convention
All commits in feature branches MUST follow Conventional Commits.

Format:

<type>(<scope>): <description>

Allowed types:
- feat
- fix
- chore
- docs
- test
- refactor
- perf
- ci
- build
The scope is mandatory and identifies the affected component or subsystem.

Examples:
feat(api): add HTTP client
fix(auth): handle expired access tokens
test(storage): cover transaction rollback
refactor(config): simplify configuration loading
docs(architecture): describe service boundaries
Commit requirements:
- Commits MUST be atomic and represent one logical change.
- Commit messages MUST describe the actual change.
- Avoid vague messages such as update, fix, changes, or WIP.
- Do not commit generated files, temporary artifacts, secrets, or unrelated modifications.
- Do not amend or rewrite commits that belong to another contributor without coordination.
The commit history inside a feature branch is intended to support development and review. It does not determine the final history of main.
5. Pull Request Requirements
5.1. Target Branch
All development PRs MUST target main.
5.2. PR Title
PR titles MUST follow this format:

<type>(<scope>): <description> (#<issue-number>)

Examples:
feat(api): W1-3 HTTP client and RFC 7807 parsing (#3)
fix(auth): handle expired refresh tokens (#12)
refactor(storage): simplify repository interfaces (#18)
Requirements:
- Use an allowed Conventional Commit type.
- Scope is mandatory.
- Description must clearly communicate the change.
- The issue number MUST be included at the end.
- The title MUST accurately describe the final changes.
The PR title becomes the final commit title in main.
5.3. PR Description
Every PR MUST contain:
1. Issue reference using a GitHub closing keyword.
2. Summary of implemented changes.
3. Verification performed.
4. Any relevant limitations or known issues.
Minimum description template:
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
For UI changes, screenshots or recordings MUST be attached when applicable.

For API or behavior changes, provide examples of the expected behavior when useful.
5.4. PR Scope
A PR MUST address exactly one issue.

The following are prohibited:
- Combining multiple unrelated issues.
- Including unrelated bug fixes.
- Including unfinished functionality.
- Leaving temporary debugging code.
- Disabling tests or weakening validation to obtain a green CI result.
If implementation reveals additional work, create a separate issue and reference it in the PR.
6. Verification and Definition of Done
Verification MUST be completed before requesting review.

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
6.1. Implementation Plan Checklist
When an issue belongs to an implementation plan, its checklist items are part of the acceptance criteria.

A task MUST NOT be considered complete while any required checklist item remains unfinished.
6.2. Definition of Done
An issue is complete only when:
- All acceptance criteria are satisfied.
- All planned changes are implemented.
- Relevant automated tests pass.
- Required local verification is complete.
- No unrelated modifications are included.
- PR description and issue references are correct.
- CI is green.
- Owner review is completed.
- Changes are merged into main.
7. Continuous Integration
CI is mandatory for every PR targeting main.

The PR MUST have all required checks completed successfully before merging.

Required CI checks:
- Automated tests.
- Application build.
- Docker build.
- pr-guard.
Additional checks may be introduced as the project evolves.
7.1. pr-guard
The pr-guard workflow MUST validate:
1. PR title matches the required Conventional Commit format.
2. PR title contains a valid issue-number suffix: (#<number>).
3. The referenced issue exists.
4. The PR targets main.
5. The source branch is up to date with origin/main.
6. The PR description contains the required closing reference.
A branch that is behind origin/main MUST fail the freshness check.

The freshness check MUST use the latest fetched origin/main reference, not a stale local branch reference.

Example:
git fetch origin
git merge-base --is-ancestor origin/main HEAD
A non-zero exit code means the feature branch must be rebased.

The CI configuration MUST treat all required checks as merge-blocking.

## 8. Review and Merge Policy

### 8.1. Mandatory Approval

Every PR MUST receive at least one explicit GitHub review approval before merging.

Requirements:

- At least **one approval** with GitHub review state `APPROVED` is mandatory.
- The approval MUST come from a user other than the PR author.
- Self-approval is prohibited.
- Approval MUST be provided by an authorized repository collaborator.
- CI success does not replace review approval.
- AI-generated reviews and automated review comments do not count as approval.
- If new changes are pushed after approval, the approval MUST be revalidated according to repository protection settings.

A PR without at least one valid approval MUST NOT be merged.

### 8.2. Unresolved Review Comments

All review conversations MUST be resolved before merging.

Requirements:

- Every review comment requiring a response or code change MUST be addressed.
- All GitHub review conversations MUST have the `Resolved` status.
- Comments MUST NOT be dismissed or resolved merely to bypass the merge restriction.
- If a requested change is rejected, the reasoning MUST be discussed and explicitly accepted by the reviewer before resolving the conversation.
- After making requested changes, the author MUST notify the reviewer and request another review when necessary.

A PR with even one unresolved review conversation MUST NOT be merged.

### 8.3. Owner Review

In addition to mandatory GitHub approval, the repository owner is responsible for ensuring that the implementation meets the engineering standards.

The owner reviews:

- Correctness of implementation.
- Compliance with issue scope and acceptance criteria.
- Architecture and design decisions.
- Code quality and maintainability.
- Test coverage and verification evidence.
- Potential regressions and security issues.

A green CI does not replace manual review.

The repository owner MUST NOT bypass mandatory approval or unresolved conversation restrictions.

### 8.4. Merge Requirements

A PR can be merged ONLY when all of the following conditions are satisfied:

- All required CI checks are green.
- The source branch is up to date with `main`.
- At least one valid GitHub approval exists.
- The approval is not stale or dismissed.
- All review conversations are resolved.
- All requested changes have been addressed.
- The issue acceptance criteria are satisfied.
- The repository owner has authorized the merge.

### 8.5. Merge Strategy

The ONLY permitted merge strategy is:

**Squash and merge**

The following strategies MUST be disabled in GitHub repository settings:

- Create a merge commit.
- Rebase and merge.

Every merged PR MUST produce exactly one commit in `main`.

This guarantees:

`1 issue = 1 PR = 1 squash commit in main`

### 8.6. Squash Commit Message

The squash commit MUST use the PR title as its commit subject.

The commit body SHOULD preserve the relevant individual commit messages from the feature branch.

Configure GitHub repository settings to use:

- Allow squash merging.
- Disable merge commits.
- Disable rebase merging.
- Default squash commit message: Pull request title and commit details.

Before completing the merge, verify the generated commit message.

The final commit subject MUST retain the exact PR title, including the issue reference.

## 9. Main Branch Protection

The `main` branch MUST be protected by GitHub repository rules or branch protection rules.

Required settings:

- Require a pull request before merging.
- Require at least 1 approving review.
- Require approval from someone other than the PR author.
- Dismiss stale pull request approvals when new commits are pushed.
- Require approval of the most recent reviewable push by someone other than its author, where supported.
- Require all mandatory CI status checks.
- Require branches to be up to date before merging.
- Require conversation resolution before merging.
- Require linear history.
- Block force pushes.
- Block branch deletion.
- Restrict direct pushes to `main`.

Only authorized reviewers may approve PRs.

Administrators MUST NOT routinely bypass repository protection rules.

### 9.1. Merge Restrictions

The following conditions MUST block merging:

| Condition | Merge allowed |
|---|---|
| CI checks failed | No |
| No approving review | No |
| Approval dismissed or stale | No |
| PR contains unresolved conversations | No |
| Branch is behind `main` | No |
| PR does not reference an issue | No |
| All requirements satisfied | Yes |

# Engineering Workflow & GitHub Contribution Rules

## 1. Core Principles

All development must follow this workflow:

`Issue → Branch → Implementation → Pull Request → Owner Review + Green CI → Squash and Merge → main`

The following principles are mandatory:

- **Issue is the unit of work.** Every code change must be associated with an issue.
- **Branch is the unit of isolation.** Every issue is implemented in its own branch.
- **Pull Request (PR) is the unit of review.** All changes must be reviewed before entering `main`.
- **Squash commit is the unit of delivery.** Each issue produces exactly one commit in `main`.
- **main is the source of truth.** Direct changes and direct pushes to `main` are prohibited.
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

Before creating a branch:

```bash
git fetch origin
git switch main
git pull --ff-only origin main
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

Before opening a PR and whenever `main` advances, synchronize the feature branch with the latest `origin/main`.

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

Live-stack verification of a task (acceptance-checklist runs against the running stack) MUST start from a clean database and initialization:

```bash
docker compose -f deploy/docker-compose.yml down -v
docker compose -f deploy/docker-compose.yml up -d --build
./scripts/smoke.sh --quick
```

`down -v` removes the data volume; `up -d --build` recreates the stack and Flyway re-applies migrations and the demo seed (`V200`); `--quick` confirms the stack is alive and a seed user can log in.

Rationale and rules:

- Mutations produced by one task's verification (work-order actions, incident creation, smoke full runs) MUST NOT leak into the next task's checks: seed state at task start is identical for every task.
- Task-boundary rule: each new task recreates the stack with a clean volume before its first live check.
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
- Required local verification is complete.
- No unrelated modifications are included.
- PR description and issue references are correct.
- CI is green.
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

A branch that is behind `origin/main` MUST fail the freshness check.

The freshness check MUST use the latest fetched `origin/main` reference, not a stale local branch reference.

Example:

```bash
git fetch origin
git merge-base --is-ancestor origin/main HEAD
```

A non-zero exit code means the feature branch must be rebased.

The CI configuration MUST treat all required checks as merge-blocking.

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

- All required CI checks are green.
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
3. Create or use a dedicated feature branch.
4. Keep changes within the issue scope.
5. Follow the commit convention.
6. Run relevant tests and verification.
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
4. Create a dedicated feature branch.
5. Implement the changes using atomic Conventional Commits.
6. Run all applicable local verification.
7. Rebase the feature branch onto the latest `origin/main`.
8. Open a PR targeting `main`.
9. Verify PR metadata and CI results.
10. Obtain explicit manual owner review.
11. Resolve review comments and rerun affected checks.
12. Squash and merge.
13. Verify that `main` contains exactly one commit for the issue.

**No step may be skipped without explicit authorization from the repository owner.**
