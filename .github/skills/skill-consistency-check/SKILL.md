---
name: skill-consistency-check
description: Check the skills in VtuberCamera_KMP_ver against the repo, each other and SKILL.md format. Use for "skill consistency check" or スキルの整合性チェック.
---

# Skill Consistency Check

Audit the skills in jtakumi/VtuberCamera_KMP_ver. Report only: change files after the user agrees to the fixes. Reply in the user's language.

## Scope

- Real skills: `.github/skills/*/SKILL.md`
- Tool-specific skills: real directories under `.claude/skills` or `.codex/skills` with no same-named directory in `.github/skills`
- Symlinks are checked for validity only; do not audit their content twice.
- General instruction files (CLAUDE.md, copilot-instructions, docs) belong to the `instruction-audit` skill. Do not repeat that audit here.

If the user names specific skills, check only those, but still compare them against all others for conflicts.

## 1. Run the existing check

`python3 scripts/check_instruction_freshness.py`

It covers skill placement (duplicated directories, broken symlinks) and paths in the main instruction files. It does NOT check paths inside SKILL.md, so do that below. For each duplicate it reports, `diff` the copy against the `.github/skills` original and say whether they are identical or have drifted.

## 2. SKILL.md format

For every skill in scope:

- YAML frontmatter exists and parses
- `name` is present and equals the directory name
- `description` is present and says both what the skill does and when to use it
- Relative Markdown links (references/, scripts/, resources/) resolve from the skill directory

## 3. Skill vs. repo

Extract verifiable claims and check each one:

- File and directory paths
- Commands and scripts, including Gradle task names and script flags. Check that they exist; do not run anything that builds, submits, pushes or deletes.
- Class, function, module and workflow names
- Labels (compare with `.github/dependabot.yml`, workflows, and `gh label list` if available)
- Statements about what is or is not implemented, checked against the code

Avoid false positives. These are not missing paths:

- Generated output (`tmp/`, `build/`)
- A bare file name that exists elsewhere in the repo or under the skill's `scripts/` directory
- Repo names (`owner/repo`), terms such as `expect/actual`, `path:line` references (strip the line numbers first)
- Placeholders and examples

Mark anything that cannot be decided from the repo as unverifiable, not as wrong. For third-party skills (those with their own LICENSE.txt), report problems but suggest no edits.

## 4. Skill vs. skill

- List every description side by side and find pairs that would trigger on the same request (review, architecture, commit and PR skills are the first places to look).
- Read the bodies of those pairs and find rules that contradict each other (commit granularity, branch naming, output format, who is allowed to push).
- Also compare against CLAUDE.md. When they conflict, say which one you think should win and why.
- Overlap alone is not a defect. Report it only if an agent could pick the wrong skill or follow opposing rules, and quote both lines.

## Report

Start with the counts, then one table ordered by severity:

| Severity | Skill | File:line | Problem | Evidence | Suggested fix |

- High: an agent would do the wrong thing (stale command, contradiction, drifted copy)
- Medium: a skill may not load or trigger correctly (missing frontmatter, ambiguous descriptions)
- Low: cosmetic, or an identical duplicate

After the table, list what was not verified and which checks found nothing. If the user approves fixes, edit the original under `.github/skills` and commit with the `per-file-commit` skill.
