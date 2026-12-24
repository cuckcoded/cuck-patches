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

The first two patches add a row to the top of the left sidebar (the community drawer).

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

How a community is told apart: by Reddit's own NSFW setting of the community, which the page of a
community reads for its 18+ gate before it shows the posts. On the page of an NSFW community every
post is unblurred, with or without the NSFW mark of the post. In the rare case that the setting of a
community was never read, the patch guesses instead: the community counts as NSFW once at least two
thirds of its posts seen on its own page are marked NSFW.

The blur works on the modern feeds, which the supported versions use.

### Hide vote buttons

Removes the upvote and downvote buttons everywhere Reddit shows them: below posts in the feeds,
on the post screen, below comments, on the side of posts in the media viewer, and in the older
comment lists, such as the comments of a profile. The score shown between the two buttons goes
with them. The other buttons (comment, share and so on) stay.

Only the buttons are removed. Other ways to vote are left as they are, such as double-tapping
where Reddit allows it, or the upvote and downvote entries Reddit can show in the menu of a
comment.

### Supported versions

Reddit 2026.37.0, 2026.40.0 and, as experimental, 2026.47.0 to 2026.49.0: the versions the Reddit
patches of Morphe Patches support at the time of writing. They are set in
[Constants.kt](patches/src/main/kotlin/app/cuck/patches/reddit/shared/Constants.kt).

## Instagram

### Pin people on the share sheet

When you share a post or reel, Instagram shows a grid of people and chats to send it to, in an
order that changes. Long-press someone in that grid to pin them: pinned people and chats always
come first, in the order you pinned them, so you don't need to search for them. Long-press them
again to unpin them, or to unpin everyone.

Instagram only lists some of your contacts in the grid. A pinned person it leaves out is still put
first, from a copy the patch saved the last time Instagram listed them. That copy is only used by
the same Instagram version that saved it: after an update, a pinned person Instagram leaves out
shows again once it lists them, in the grid or in a search. Search results keep Instagram's own
order.

Group chats can be pinned too. A group is told apart by its members, so a group whose members
change is no longer pinned.

### Supported versions

Instagram 457.0.0.55.73 and 439.0.0.37.89, the versions the patch was checked against. It finds
Instagram's code by what it does rather than by its obfuscated names, so other versions may work
too, but they are not tested. They are set in
[Constants.kt](patches/src/main/kotlin/app/cuck/patches/instagram/shared/Constants.kt).

## Patches list

<!-- PATCHES_START -->
> **[v1.2.1](https://github.com/cuckcoded/cuck-patches/releases/tag/v1.2.1)**&nbsp;&nbsp;&middot;&nbsp;&nbsp;`main`&nbsp;&nbsp;&middot;&nbsp;&nbsp;**3 patches** across **2 apps**&nbsp;&nbsp;&middot;&nbsp;&nbsp;[Full details](PATCHES.md)

| # | App | Patches | Version | Package |
|---|---|---|---|---|
| 1 | [**Instagram**](PATCHES.md#instagram-cominstagramandroid) | 1 | `457.0.0.55.73`, `439.0.0.37.89` | [`com.instagram.android`](https://play.google.com/store/apps/details?id=com.instagram.android) |
| 2 | [**Reddit**](PATCHES.md#reddit-comredditfrontpage) | 2 | `experimental 2026.49.0`, `experimental 2026.48.0`, `experimental 2026.47.0`, `2026.40.0`, `2026.37.0` | [`com.reddit.frontpage`](https://play.google.com/store/apps/details?id=com.reddit.frontpage) |
<!-- PATCHES_END -->

## Development

- Patches are in [patches/](patches/src/main/kotlin/app/cuck/patches) (Kotlin), and the code they
  add to the app is in [extensions/](extensions) (Java), one module per app.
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
[Morphe Patches](https://github.com/MorpheApp/morphe-patches). The Instagram patch was written with
[HushGram](https://github.com/SysAdminDoc/HushGram) as a reference for Instagram's share sheet. Licensed under the
[GPLv3](LICENSE), with the additional terms in the [NOTICE](NOTICE).
