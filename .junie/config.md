# GitHub Repository Configuration

This `.junie` folder contains configuration and guidance for Claude Code when working with the Health Coach project.

## Repository Information

- **Repository URL:** `https://github.com/bigtlb/healthcoach.git`
- **SSH URL:** `git@github.com:bigtlb/healthcoach.git`
- **Display Name:** bigtlb/healthcoach (Health Coach)

## GitHub API Access

When asked to check open issues, PRs, or repository status:

1. Use the repo URL above for WebFetch requests
2. Check project `.github/workflows/ci.yml` or similar for CI URLs
3. Reference `.junie/guidelines.md` for working patterns

## Guidelines Summary

- Always check this `.junie/` folder first for context when starting work on GitHub-related tasks
- For issue lists: use `WebFetch` with the API endpoint or direct GitHub URL
- When reviewing code, consider related issues in `.github/issues/` if they exist
- PR templates and commit conventions may be documented in project root

---

🤖 Generated with [Claude Code](https://claude.com/claude-code)
