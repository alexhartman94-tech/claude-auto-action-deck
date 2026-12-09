# Uploading Claude Auto to Google Play (internal testing)

1. Open the latest release on GitHub (Releases, top of the list) and download `claude-auto-build-N-play.aab`.
2. Play Console > Claude Auto > Testing > **Internal testing** > **Create new release** > upload the `.aab` >
   Next > **Save and publish**. (First time: accept Play App Signing when asked.)
3. Internal testing > **Testers**: make sure your Google account is on the list, open the **opt-in link**
   on your phone, accept, then install Claude Auto from the Play Store page it shows.

Before the first Play install, uninstall the sideloaded Claude Auto (it has a different signature).
After that, every new build installs as a normal Play update.
