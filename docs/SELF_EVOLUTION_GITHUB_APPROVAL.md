# Jarvis GitHub approval workflow

## Goal

Jarvis may investigate failures and prepare source-code proposals. A proposal is
pushed to a dedicated branch named `jarvis/proposal/<short-description>`.
The workflow in `.github/workflows/jarvis-proposal-review.yml` runs unit tests
and a debug build in an isolated verification job. Only after both succeed does
a separate job open a pull request against `jarvis-self-evolution`.

## Approval boundary

- The proposal branch is isolated from `main` and the development base branch.
- The verification job has only read access to repository contents.
- Checkout sets `persist-credentials: false`, so the checkout token is not left
  in Git configuration for proposal build scripts to read.
- Pull-request write permission exists only in a separate job that does not
  check out or execute proposal code.
- A passing build is evidence for review, not permission to merge.
- A human must inspect the full diff and explicitly merge the pull request.
- APK release/signing remains a separate human-controlled process.
- Failed tests or builds prevent the PR-creation job from running.

## Required branch convention

Use `jarvis/proposal/<short-description>`, for example
`jarvis/proposal/fix-screen-reader-null-node`.

The proposal must already exist on GitHub before the push-triggered workflow
can verify it. This workflow does not yet provide the Android app with a GitHub
credential or implement the app-to-GitHub upload transport.

## Credential architecture for the future Android integration

Do not embed a personal access token, GitHub App private key, or repository
write credential in the APK, source code, logs, or diagnostic bundles.

The future integration must use a user-authorized GitHub App/OAuth flow or a
separate trusted backend. Keep credentials outside the Android package, use
least-privilege repository-scoped permissions, allow revocation, and require
the user to initiate or approve repository writes. Never expose credentials to
the model prompt or arbitrary shell commands.

## Current scope and limitations

This is the first GitHub-side approval gate. It does not yet:
- let the installed Jarvis app push proposal branches;
- generate code patches automatically;
- enforce branch protection or required reviewers;
- guarantee that a green debug build is safe on every physical device;
- merge pull requests or release APKs.

Those capabilities require separate implementation and device testing. The
existing in-app `SelfCodeWorkspace` remains a proposal store, not a Git client
or hot-code-reloader.
