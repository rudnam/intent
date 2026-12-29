# Notes for AI agents

Intent: Go server, web app (`web/`), and native Android app (`app/`).

## Before making changes

- **State your plan and confirm first.** Before editing files, running state-changing commands (git, PRs, deploys, browser actions), or installing tools, briefly explain what you plan to do and wait for the user to confirm—unless the user explicitly tells you to go ahead without asking.
- **Preview UI changes before implementing.** For any visible UI change (web or Android), render a visual preview/mockup of what it will look like first (e.g., an inline interactive HTML mockup or rendered preview) and get the user's sign-off before changing the actual UI code.

## Show the user what changed

The user reviews changes in the pull request—not by deploying them, and not in long chat recaps.

- **Present changes in the PR first, chat second.** Put the full summary of what changed, why, verification results, and any visual walkthroughs/reports in the **PR description** and **PR Artifacts tab** (`gh pr-artifact publish` for custom reports/walkthroughs, plus the CI-published `android-screenshots`). Keep the chat reply brief: link to the PR (and its Artifacts tab when relevant), highlight only key decisions or open questions, and avoid repeating the full PR write-up in chat.
- On pull requests, CI publishes Roborazzi screenshots as `android-screenshots` to the PR's **Artifacts** tab alongside the `screenshots` workflow artifact.

## Verification & Rules

- Run `./scripts/check.sh` after every edit (`go vet ./...`, `go test -race -count=1 ./...`, and `web` typecheck + tests).
- Test Go endpoints against real SQLite rather than introducing mocked DB/Store interfaces.
- Never weaken test assertions, skip tests, loosen linters, or delete checks to make failing tests pass.
