---
name: deliver-feature
description: Take one Customer 360 feature from idea to a reviewed pull request using the role agents (story-writer, planner, backend-dev, widget-dev, test-writer, security-reviewer), with human approval between stages. Use when the user asks to build a feature or a phase from the HLD.
---

# Deliver a feature

Input: a feature name and a short description (or an HLD section). Work on a new branch named
`feat/<feature-slug>`. Stop at every **CHECKPOINT** and wait for the human.

## Stage 1. Stories
Use the `story-writer` agent. It writes `docs/stories/<feature-slug>.md` using the `user-stories` skill.
Show the human the story titles, the † assumptions and the open questions.
**CHECKPOINT:** the human approves or edits the stories. Do not plan until they do.

## Stage 2. Plan
Use the `planner` agent. It writes `docs/plans/<feature-slug>.md`: tasks, the files each task touches,
the acceptance criteria each task satisfies, and which tasks can run in parallel (no shared files).
**CHECKPOINT:** the human approves the plan.

## Stage 3. Build
- Backend tasks → `backend-dev`. Widget and Deluge tasks → `widget-dev`.
- Run tasks in parallel only when the plan marks them parallel and they share no files.
- Each agent finishes with: files changed, what it ran, what it could not verify.

## Stage 4. Tests
Use the `test-writer` agent: one or more tests per acceptance criterion that code can check.
Run `cd backend && mvn -q -B test`. If tests fail, send the failure back to the agent that owns the code.
Repeat at most three times, then stop and report to the human.

## Stage 5. Security review
Use the `security-reviewer` agent on the full branch diff (`git diff origin/main...HEAD`).
Fix every finding marked BLOCKER through the owning agent, then review again.

## Stage 6. Hand-off
Commit with a message that lists the stories delivered. Push the branch.
Report to the human, in this order:
1. What was built, story by story.
2. Test result, and anything not run (for example, Deluge cannot run locally).
3. Security review result.
4. What the human must do: deploy steps, CRM setup, manual checks.
**CHECKPOINT:** the human verifies in a sandbox CRM org and merges. Never merge yourself.
