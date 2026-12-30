---
name: plane-tasks
description: Track Seal work in the self-hosted Plane (Jira alternative) through the `plane` MCP server - create, find and update work items in the SEAL project, labels, modules, states, comments and links. Use when the user asks to create, list or update tasks, tickets, issues or a backlog, when an approved plan needs work items, when tracked work starts or ends, or when a bug or follow-up should be recorded.
---

# Track work in Plane

| | |
|---|---|
| Workspace slug | `seal` |
| Project id | `e2ee0709-ecdb-4739-b5bc-016f5cd6f34b` |
| Identifier | `SEAL` (work items are `SEAL-8`) |

Work only in this project, and only through the MCP server, not the browser. This repository is public: don't write the
server address or links to Plane into files, commits or pull requests. Refer to items by identifier.

## Tools

The `plane` MCP server has one tool per resource with an `action` parameter. Load them with ToolSearch
(`plane`) and read the tool description for the exact parameters:

- `workitem`: `create`, `list`, `retrieve`, `update`
- `state`, `label`, `module`, `cycle`: look up ids here before using them; never guess ids
- `workitem_comment`, `workitem_link`: comments, links (commits, plans, PRs)

This is Plane **Community Edition**, whose API has no pages (wiki), epics, work item types, custom properties, time
tracking, initiatives, dashboards or releases. The server still lists those tools; they fail. `pql` filters are
not supported either: list the items and filter them yourself. Write long documents in `plans/` or `docs/` and link them.

If the tools are missing, the user has to set up the server: [SETUP.md](SETUP.md). Say so, list what still needs
logging, and carry on with the work. Never ask for the API key in chat, and never read, print or commit it.

## Who does what

The main session creates and updates work items. Subagents don't write to Plane: they report bugs and follow-ups in their
result, and the main session records them.

## When to create or update

- **The user asks** for a task, ticket or backlog item: create it.
- **A plan is approved:** create one work item per plan phase, or per task when the user wants that detail. Link the plan
  file. The plan in `plans/` stays the source of truth for details; don't copy it all over.
- **Work starts or ends:** move the item to In Progress, then to Done. Done needs the acceptance criteria met and
  the Gradle tests for the changed modules green; add a short comment with the commit or PR and the verification result.
- **A bug or follow-up turns up** that won't be fixed now: create a Backlog item, and mention it to the user.

Search for an existing item first, so there are no duplicates. Creating and updating items in this project needs no extra
approval. Ask before you delete or archive anything, change states, members or project settings, or create more than
about 15 items at once, unless the user already asked for them.

## Writing a work item

- **Title:** short and specific, imperative: "Reject SCTs with a future timestamp".
- **Description** (`description_html`): context, expected result, acceptance criteria as a list, links to the plan, code
  paths or GitHub issue. For bugs: steps, expected, actual, platform. Say so when public API changes.
- **Dependencies:** write "Depends on SEAL-<n>" in the description, because the API returns errors for relations.
- **Priority:** `urgent`, `high`, `medium`, `low` or `none`. Use `none` if the user gave no hint.
- **Labels:** reuse existing ones; create a new label only when it will be used again (`bug`, `core`, `ktor`, `docs`).
- Write in English. No secrets or tokens.

Report the item's identifier to the user, for example `SEAL-8`.
