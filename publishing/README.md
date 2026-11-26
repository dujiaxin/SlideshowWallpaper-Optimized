# Personal F-Droid repository

GitHub Pages serves the signed files under `/fdroid/repo/`. GitHub Actions builds APKs and deploys public files. Two separate signing keys stay on your computer. The APK signing key establishes which builds Android accepts as updates. The F-Droid repository key authenticates the repository index.

## First release

1. Push the source to your public GitHub fork and select **GitHub Actions** under **Settings → Pages → Build and deployment → Source**. Restrict the `github-pages` environment to your default branch. Keep the fork public while distributing binaries and keep the corresponding source available for each release.
2. Install JDK 17, Android SDK Build Tools 34.0.0, and [F-Droid server tools](https://f-droid.org/docs/Installing_the_Server_and_Repo_Tools/). Set `ANDROID_HOME` to the SDK directory. From a clean, tagged source checkout, run `./gradlew testDebugUnitTest lintDebug assembleRelease`. You can also use the unsigned CI artifact from that tag. Save the source with `git archive --format=tar.gz --prefix=SlideshowWallpaper/ -o slideshow-wallpaper-12r-src.tar.gz HEAD` and attach it to the matching public GitHub release.
3. Create a private, access-restricted directory outside the Git checkout and shared folders. Run the commands below in your shell. Use unique passwords stored in a password manager and back up both keystores and their recovery information in encrypted storage.

   ```sh
   PRIVATE_DIR=/absolute/path/to/private/signing-directory
   umask 077
   mkdir -p "$PRIVATE_DIR/fdroid"
   keytool -genkeypair -storetype PKCS12 -keystore "$PRIVATE_DIR/app-signing.p12" \
     -alias slideshow-12r -keyalg RSA -keysize 3072 -validity 10000
   (cd "$PRIVATE_DIR/fdroid" && fdroid init)
   chmod 600 "$PRIVATE_DIR/fdroid/config.yml"
   ```

   Edit the existing fields in the generated private `config.yml`. Set `repo_name` to `Slideshow Wallpaper 12R` and `repo_url` to the actual Pages URL ending in `/fdroid/repo`. An example is `https://OWNER.github.io/SlideshowWallpaper/fdroid/repo`. Use the actual Pages base URL if the fork has a different name or uses a custom domain.

4. From the source checkout, sign the aligned APK and generate the signed F-Droid index. The example uses version code 15. Use a new version code for each update and reuse both keys.

   ```sh
   BUILD_TOOLS="$ANDROID_HOME/build-tools/34.0.0"
   PACKAGE=io.github.dujiaxin.slideshowwallpaper
   VERSION_CODE=15
   APK="$PRIVATE_DIR/fdroid/repo/${PACKAGE}_${VERSION_CODE}.apk"

   mkdir -p "$PRIVATE_DIR/fdroid/repo" "$PRIVATE_DIR/fdroid/metadata"
   "$BUILD_TOOLS/zipalign" -f -p 4 app/build/outputs/apk/release/app-release-unsigned.apk \
     "$PRIVATE_DIR/aligned.apk"
   "$BUILD_TOOLS/apksigner" sign --ks "$PRIVATE_DIR/app-signing.p12" \
     --ks-key-alias slideshow-12r --out "$APK" "$PRIVATE_DIR/aligned.apk"
   "$BUILD_TOOLS/apksigner" verify --verbose --print-certs "$APK"
   rm -f "$APK.idsig"
   cp "publishing/$PACKAGE.yml" "$PRIVATE_DIR/fdroid/metadata/"
   # Set SourceCode in the copied metadata to the URL of the public fork.
   (cd "$PRIVATE_DIR/fdroid" && fdroid update)
   jarsigner -verify "$PRIVATE_DIR/fdroid/repo/entry.jar"
   keytool -printcert -jarfile "$PRIVATE_DIR/fdroid/repo/entry.jar"
   ```

   The local smoke test used `fdroidserver 2.4.4` with `androguard 4.1.3`. If that server version fails with an `AttributeError` from `androguard 4.1.4`, use `4.1.3` in the F-Droid tools' virtual environment.

   The final command prints the F-Droid repository certificate. Save its SHA-256 fingerprint, removing colons for the URL. The APK certificate printed by `apksigner` is a separate fingerprint.

5. Create a dedicated `fdroid-pages` branch in a separate checkout. Stage the generated **public** repository at `public/fdroid/repo/`. Stage only the signed APKs, index files and generated public resources. Keep `config.yml`, keystores, passwords, and private working files outside the checkout. Review the staged file list, commit, and push the branch. Attach the matching source archive to the public release before deployment.
6. On the default branch, run **Actions → Publish signed F-Droid repository → Run workflow**. Check that the deployed URL serves `index.jar`, `entry.jar`, and the APK over HTTPS. Rebuild and sign the indexes before each deployment.

## Install on a OnePlus 12R

1. Open F-Droid, go to **Settings → Repositories**, and add the deployed URL with `?fingerprint=YOUR_REPOSITORY_SHA256` appended. Compare the fingerprint shown in F-Droid with the value printed locally.
2. Refresh F-Droid, install **Slideshow Wallpaper 12R**, open it, and choose locally available images in the system picker. Tap the wallpaper preview and apply it using the system wallpaper screen.
3. For a quick sideload, use the debug APK. Before switching from the debug build to the F-Droid release, uninstall the debug build to clear the signature conflict. Uninstalling also clears the selected images and settings. The original upstream app has a different package ID and can coexist with the fork.

## Device checks

On the OnePlus 12R, select several images, including a large portrait and a panorama. Confirm the configured interval on the home screen, then open another full-screen app and return. Verify that a long hidden period does not cause a burst of advances. Move or delete one selected file, then confirm the slideshow reaches the next readable image. Delete all selected entries, then add images again. Check the selected crop/scroll mode in preview and in the launcher, then restart the phone to verify that Android retained the selected URI grants. OxygenOS controls launcher scrolling and lock-screen wallpaper placement.
