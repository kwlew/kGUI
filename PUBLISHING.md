# Publishing kGUI

The default build is local and unsigned. A release uses `dev.kwlew:kgui:X.Y.Z` from a Git tag named `vX.Y.Z`. The examples use 1.0.0. Choose one upload method per version. Both leave final approval in the [Central Portal](https://central.sonatype.com/publishing/deployments).

## Before releasing

1. Confirm `dev.kwlew` is verified in Central and the public signing key is available on a [supported keyserver](https://central.sonatype.org/publish/requirements/gpg/).
2. Commit the chosen license in a root `LICENSE` file, with the license title on its first line. The POM uses that title and links to the license at the release tag. Gradle includes the file under `META-INF` and blocks staging without it.
3. Generate a [Central user token](https://central.sonatype.com/usertoken). Use its username and password for publishing. Keep credentials outside the repository.
4. Use JDK 25 and run the following credential-free checks. The second command lists the staging tasks without executing them.

```sh
./gradlew clean build publishToMavenLocal -PreleaseVersion=1.0.0
./gradlew -PcentralRelease -PreleaseVersion=1.0.0 publishToMavenCentral --dry-run
```

Inspect the JARs in `build/libs` and the POM in `build/publications/library/pom-default.xml`. Check the license, version and source URL. Paper should stay out of the runtime dependencies.

## GitHub Actions

Create the [maven-central environment](https://github.com/kwlew/kGUI/settings/environments) under repository Settings → Environments. Limit deployments to trusted release tags, protect the tag pattern and enable reviewer approval where available. Configure these environment secrets.

| Secret | Value |
| --- | --- |
| `MAVEN_CENTRAL_USERNAME` | Token username |
| `MAVEN_CENTRAL_PASSWORD` | Token password |
| `SIGNING_KEY` | ASCII-armored private signing key, including header and footer |
| `SIGNING_PASSWORD` | Passphrase protecting that key |

Use a dedicated release key for CI. Uploading a public key to a keyserver does not provide the private key to GitHub. To transfer a passphrase-protected signing key directly to the environment secret with an authenticated GitHub CLI, replace `YOUR_FINGERPRINT` below. Skip this if you prefer local signing.

```sh
gpg --armor --export-secret-keys YOUR_FINGERPRINT | gh secret set SIGNING_KEY --repo kwlew/kGUI --env maven-central
```

Push the workflow and reviewed changes to the repository before tagging the intended commit. **Pushing this tag starts the staging workflow.**

```sh
git tag -a v1.0.0 -m "kGUI 1.0.0"
git push origin v1.0.0
```

The [release workflow](.github/workflows/release.yml) tests without publishing credentials first. A separate job signs and uploads. To retry, check Central for an existing deployment before rerunning the workflow on the same tag.

## Local signing alternative

Use this route to keep the private key on your machine. Disable the tag workflow before pushing a release tag if using this method. Set the following values in your user-level `~/.gradle/gradle.properties`, accessible only to your user. Replace all placeholders.

```properties
mavenCentralUsername=TOKEN_USERNAME
mavenCentralPassword=TOKEN_PASSWORD
signing.gnupg.keyName=YOUR_FINGERPRINT
```

Check out the reviewed release tag. With the matching private key available to GPG, run the staging command. Your GPG agent handles passphrase entry.

```sh
./gradlew --no-daemon --no-configuration-cache -PcentralRelease -PreleaseVersion=1.0.0 publishToMavenCentral
```

## Approve the release

Review the deployment in Central. After validation, confirm the coordinates, artifacts and signatures. Select **Publish** only when ready. Published releases are immutable. If validation fails, inspect the error and correct it before retrying. See the [Central publishing guide](https://central.sonatype.org/publish/publish-portal-guide/) and [Gradle publishing plugin documentation](https://vanniktech.github.io/gradle-maven-publish-plugin/central/).
