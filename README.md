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

It clears what the app stores on the device; it does not send anything to Reddit.

### Hide NSFW posts outside NSFW communities

Hides NSFW posts from the feeds (Home, Popular, search, other communities and so on), but keeps
them when you visit an NSFW community, and in Reddit's own NSFW feed.

Adds an **NSFW filter** row to turn the filter on or off. It is on by default. Refresh the feed
after changing it.

How a community is told apart: Reddit marks every post of an NSFW community as NSFW. A community
counts as SFW once one of its posts without the NSFW mark is seen; until then, its NSFW posts are
shown. So in an SFW community whose first posts are all marked NSFW, those posts can show until an
SFW post of that community loads.

The filter works on the modern feeds, which the supported versions use.

### Supported versions

Reddit 2026.37.0, 2026.40.0 and, as experimental, 2026.47.0 to 2026.49.0: the versions the Reddit
patches of Morphe Patches support at the time of writing. They are set in
[Constants.kt](patches/src/main/kotlin/app/cuck/patches/reddit/shared/Constants.kt).

## Patches list

<!-- PATCHES_START -->
> **[v1.0.0](https://github.com/cuckcoded/cuck-patches/releases/tag/v1.0.0)**&nbsp;&nbsp;&middot;&nbsp;&nbsp;`main`&nbsp;&nbsp;&middot;&nbsp;&nbsp;**2 patches** across **1 app**&nbsp;&nbsp;&middot;&nbsp;&nbsp;[Full details](PATCHES.md)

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
