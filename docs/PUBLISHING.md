# Publishing Inheritance Lens

This is the shortest path to a first JetBrains Marketplace release.

## Before Publishing

- Confirm the plugin is installed locally from `build/distributions/Inheritance Lens-0.1.2.zip`.
- Confirm the Marketplace screenshots in `docs/images/` are current.
- Optional: add a plugin icon at `src/main/resources/META-INF/pluginIcon.svg`. A matching dark icon can go at `src/main/resources/META-INF/pluginIcon_dark.svg`.
- Review the Marketplace description in `src/main/resources/META-INF/plugin.xml`.
- Review release notes in `CHANGELOG.md` and the `<change-notes>` block in `plugin.xml`.
- Create a JetBrains Marketplace vendor profile for `Code D'If, LLC`.
- Generate a JetBrains Marketplace publishing token.
- Generate plugin signing credentials, then store them as secrets instead of committing them.

## Build And Verify

For the release artifact, run:

```bash
./gradlew clean test verifyPlugin buildPlugin
```

The ZIP to upload is:

```text
build/distributions/Inheritance Lens-0.1.2.zip
```

If `buildSearchableOptions` fails locally because another IntelliJ IDEA instance is open, close that IDE and rerun the command. For local testing only, you can skip searchable options:

```bash
./gradlew buildPlugin -x buildSearchableOptions -x prepareJarSearchableOptions -x jarSearchableOptions
```

## First Marketplace Upload

Use the Marketplace web UI for the first release:

1. Open JetBrains Marketplace and choose to upload a new plugin.
2. Upload `build/distributions/Inheritance Lens-0.1.2.zip`.
3. Set the vendor to `Code D'If, LLC`.
4. Add the screenshots from `docs/images/`.
5. Use the plugin description from `plugin.xml`.
6. Use the release notes from `CHANGELOG.md`.
7. Submit the plugin for JetBrains review.

## Publishing Token

Create the publishing token from your JetBrains Marketplace profile. Use it locally as `PUBLISH_TOKEN` or store it in GitHub Actions as a repository secret named `PUBLISH_TOKEN`.

The Gradle build is already wired to read:

```text
PUBLISH_TOKEN
PUBLISH_CHANNEL
```

`PUBLISH_CHANNEL` is optional. If it is not set, the plugin publishes to the default Marketplace channel.

## Signing Secrets

The Gradle build is also wired to read:

```text
CERTIFICATE_CHAIN
PRIVATE_KEY
PRIVATE_KEY_PASSWORD
```

For GitHub Actions, add all three under `Settings | Secrets and variables | Actions`.

For local publishing, export them in your shell before running `publishPlugin`. Do not commit these values.

## Publish From Gradle

After the plugin exists in Marketplace and secrets are configured, publish with:

```bash
./gradlew publishPlugin
```

That task signs the plugin when signing secrets are available and uploads the ZIP to JetBrains Marketplace using `PUBLISH_TOKEN`.

## Publish From GitHub

The repository already has a release workflow:

1. Add these GitHub Actions secrets: `PUBLISH_TOKEN`, `CERTIFICATE_CHAIN`, `PRIVATE_KEY`, and `PRIVATE_KEY_PASSWORD`.
2. Push the release-ready changes to `main`.
3. Let the Build workflow create a draft GitHub release.
4. Review the draft release notes.
5. Publish the GitHub release.
6. The Release workflow runs `./gradlew publishPlugin` and uploads the plugin ZIP as a GitHub release asset.

## Official References

- JetBrains publishing docs: https://plugins.jetbrains.com/docs/intellij/publishing-plugin.html
- JetBrains plugin signing docs: https://plugins.jetbrains.com/docs/intellij/plugin-signing.html
- JetBrains Marketplace upload guidelines: https://plugins.jetbrains.com/docs/marketplace/uploading-a-plugin.html
- JetBrains Marketplace image guidelines: https://plugins.jetbrains.com/docs/marketplace/plugin-logo-and-screenshots.html
