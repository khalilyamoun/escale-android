# F-Droid

Escale is distributed through F-Droid and GitHub releases. There is no Google Play build.

## What F-Droid reads from this repository

- `fastlane/metadata/android/en-US/`: title, short and full description, `changelogs/<versionCode>.txt`,
  `images/icon.png`, `images/featureGraphic.png` and `images/phoneScreenshots/`.
- Version tags `v<versionName>`. The recipe uses `UpdateCheckMode: Tags` and `AutoUpdateMode: Version`, so
  each new tag becomes a new F-Droid build without editing the recipe.
- The release build needs no signing values. F-Droid builds unsigned and signs with its own key.

## One-time listing

1. Make the repository public at `github.com/khalilyamoun/escale-android`.
2. Release `v1.0.0` with `scripts/release.sh 1.0.0`.
3. Open a merge request on `gitlab.com/fdroid/fdroiddata` that adds
   [com.kyamoun.escale.yml](com.kyamoun.escale.yml) as `metadata/com.kyamoun.escale.yml`. F-Droid reviewers
   may adjust the `sudo` lines to their current build server.

## Every release after that

```sh
# Write fastlane/metadata/android/en-US/changelogs/<next versionCode>.txt, then:
scripts/release.sh 1.0.1
```

F-Droid's update checker finds the tag, builds it and publishes it, usually within a few days.

## Signatures

GitHub release APKs are signed with the maintainer key. F-Droid APKs are signed with F-Droid's key. Android
does not update one from the other, so moving between them needs an export, a reinstall and an import.
Reproducible builds would let F-Droid ship the maintainer signature; that can be added later.
