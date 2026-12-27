A release is a tag. GitHub builds both apps, and the version comes from the tag.

```sh
git tag v1.2.3 && git push origin v1.2.3
```

Or on the website: *Releases, Draft a new release*, type the new tag, choose `main`, and publish.

| Workflow | What it does |
|---|---|
| [`apk.yaml`](https://github.com/RayvenClaw/noteket/blob/main/.github/workflows/apk.yaml) | Runs the checks, builds and signs the APK, attaches it to the release |
| [`ios.yaml`](https://github.com/RayvenClaw/noteket/blob/main/.github/workflows/ios.yaml) | Runs the tests in the simulator, builds the IPA, attaches it to the same release. It is slower than the APK |

Each file comes with its `.sha256`.

## Before

* `sh scripts/check.sh` passes.
* Something changed for iOS? Run the workflow *ios* by hand first: *Actions, ios, Run workflow*. That builds without releasing. *apk* can be run by hand too, and is then not signed.
* The tag must be like `v1.2.3`, and the version higher than the last one: Android installs an update only then.

## Secrets

The APK needs two secrets of the repository (*Settings, Secrets and variables, Actions*):

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | `base64 -w0 ~/noteket-key/noteket.p12` |
| `ANDROID_KEYSTORE_PASSWORD` | `cat ~/noteket-key/password` |

Without them, or with another key than that of the earlier releases, the workflow stops before it builds. The IPA needs no secret.

> **Caution:** The signing key cannot be replaced. If it is lost, nobody can update the app any more without removing it first. Keep a copy outside of the computer, and never commit it.
