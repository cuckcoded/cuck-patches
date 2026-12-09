# Cuck Patches

Personal [Morphe](https://github.com/MorpheApp) patches for apps I use, for educational purposes.
This is not a Morphe project; it is a separate patch bundle for use with Morphe Manager.

## How to use these patches

Add this repository to Morphe Manager as a patch source: https://github.com/cuckcoded/cuck-patches

<a href="https://morphe.software/add-source?github=cuckcoded/cuck-patches">
  <img src=".github/assets/add-to-morphe.svg" alt="Add to Morphe" height="48">
</a>

Morphe Manager downloads the patches from the releases of this repository. A release is created
by [release.yml](.github/workflows/release.yml) when `feat:` or `fix:` commits reach the `main`
branch (stable) or the `dev` branch (pre-release).

## Reddit

Both patches add a row to the top of the left sidebar (the community drawer).

### Clear history button

Adds a **Clear history** row. Tapping it asks for confirmation, then clears, for every account on
the device (including anonymous browsing):

- the recent searches,
- the recently visited communities shown in the sidebar,
- the posts in **History > Recent** (marked as not seen again, as Reddit's own "Clear history" does).

Reddit then restarts, because it keeps what it read in memory and would show it again until then.

Since 2026 Reddit also keeps the recent searches of a logged-in account on its servers. For those,
the patch does what Reddit's own **Clear all** of the search screen does: it hides the earlier
searches right away, and Reddit deletes them on its servers the next time it syncs the search
history.

### Blur NSFW posts outside NSFW communities

Blurs the images, galleries and videos of NSFW posts everywhere (Home, Popular, search, other
communities, Reddit's NSFW feed and so on) except on the page of an NSFW community, where NSFW
posts are shown unblurred, even with Reddit's own **Blur mature content** setting on. A post opened
from the page of an NSFW community is shown unblurred too. Tap a blurred image to see it, as with
Reddit's own blur. Spoilers and quarantined posts stay blurred.

The blur is Reddit's own: Reddit sends a blurred copy of NSFW media with each post, and the patch
tells the app to show it. A post whose media comes without a blurred copy is hidden instead.

Adds an **NSFW filter** row to turn the blur on or off. It is on by default. Refresh the feed
after changing it.

How a community is told apart: Reddit marks NSFW posts as NSFW. In an NSFW community nearly every
post has the mark, though a pinned post of the moderators often has none. So a community counts as
NSFW once at least two thirds of its posts seen on its own page have the mark, and then every post
on its page is unblurred, with or without the mark. Until enough posts of a community have loaded,
for example when its first page starts with several pinned posts, its NSFW posts can stay blurred.

The blur works on the modern feeds, which the supported versions use.

### Supported versions

Reddit 2026.37.0, 2026.40.0 and, as experimental, 2026.47.0 to 2026.49.0: the versions the Reddit
patches of Morphe Patches support at the time of writing. They are set in
[Constants.kt](patches/src/main/kotlin/app/cuck/patches/reddit/shared/Constants.kt).

## Patches list

<!-- PATCHES_START -->
> **[v1.1.0](https://github.com/cuckcoded/cuck-patches/releases/tag/v1.1.0)**&nbsp;&nbsp;&middot;&nbsp;&nbsp;`main`&nbsp;&nbsp;&middot;&nbsp;&nbsp;**2 patches** across **1 app**&nbsp;&nbsp;&middot;&nbsp;&nbsp;[Full details](PATCHES.md)

| # | App | Patches | Version | Package |
|---|---|---|---|---|
| 1 | [**Reddit**](PATCHES.md#reddit-comredditfrontpage) | 2 | `experimental 2026.49.0`, `experimental 2026.48.0`, `experimental 2026.47.0`, `2026.40.0`, `2026.37.0` | [`com.reddit.frontpage`](https://play.google.com/store/apps/details?id=com.reddit.frontpage) |
<!-- PATCHES_END -->

## Development

- Patches are in [patches/](patches/src/main/kotlin/app/cuck/patches) (Kotlin), and the code they
  add to the app is in [extensions/](extensions/reddit/src/main/java/app/cuck/extension) (Java).
- Build with `./gradlew buildAndroid`. The patch bundle is `patches/build/libs/patches-*.mpp`, which
  Morphe Desktop can apply like any other patch bundle.
- The Morphe build tools come from GitHub Packages, which needs a GitHub token with the
  `read:packages` scope, set as `gpr.user` and `gpr.key` in `~/.gradle/gradle.properties` or as
  `GITHUB_ACTOR` and `GITHUB_TOKEN`. GitHub Actions has one already. Without a token, publish
  [morphe-patcher](https://github.com/MorpheApp/morphe-patcher) and
  [morphe-patches-gradle-plugin](https://github.com/MorpheApp/morphe-patches-gradle-plugin)
  to Maven local (`./gradlew publishToMavenLocal` in each), which this build looks at first.
- Use semantic commit messages: `feat:` and `fix:` create a release, `chore:` does not.
- Do not edit the generated files (`patches-list.json`, `patches-bundle.json`, `PATCHES.md`,
  `CHANGELOG.md`) by hand; `release.yml` updates them.

## Credits and license

Based on the [Morphe Patches template](https://github.com/MorpheApp/morphe-patches-template), and the
sidebar and feed hooks are based on the Reddit patches of
[Morphe Patches](https://github.com/MorpheApp/morphe-patches). Licensed under the
[GPLv3](LICENSE), with the additional terms in the [NOTICE](NOTICE).
