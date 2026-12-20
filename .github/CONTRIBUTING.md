# Contributing to Freedive

Start with a regression test for one of the [example commands](../docs/ANDROID.md#try-a-command). For a new permission, model or cross-app action, open an issue describing the user benefit, data flow and refusal behavior first.

1. Fork the repository, branch from an up-to-date main and keep the change focused.
2. Add a reproducible example using invented data. Include one case that must stop. Keep personal screen content, credentials, signing files, model weights and local SDK paths out of Git.
3. Run `git diff --check`. Open changed Markdown links in preview. For Android changes, follow the build instructions in the implementation PR or README and report the checks actually run.
4. Explain the outcome, failure behavior and test environment in the PR. Distinguish simulated results from device observations. Link the issue and disclose any untested steps.

For a [model provider](../docs/custom-models.md), test model selection, credential isolation, cancellation and malformed replies. Use a synthetic server for automated tests. Verify that switching providers resets screen consent, prevents further requests to the previous server and preserves the [action limits](../docs/control-commands.md#pause-review-and-stop).

Contributions are under the [MIT license](../LICENSE). Keep third-party notices intact and identify the origin and license of new dependencies. See [project memory](../AGENTS.md) for the shared execution contract.
