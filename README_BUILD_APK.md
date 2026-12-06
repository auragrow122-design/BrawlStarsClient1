# Brawl Stars Client (Android Project)

## Real Features (Over Official Brawl Stars: com.supercell.brawlstars)
- Official Brawl Stars Launcher & Game Mode switch
- Floating WindowManager HUD Overlay (Live FPS, Refresh Hz, RAM, Battery Temp, Safe-Zone clamping)
- MediaProjection Screen Detection & Touch-Passthrough Highlight Layer
- Force 120 FPS & Performance Display Mode (official Android APIs, restores settings on disable)

## Training Mode Only (Isolated Arena, Does NOT Modify Brawl Stars)
- Auto Aim, Trigger Bot, Auto Dodge, ESP, Aim Settings, and Saved Profiles

## Option 1: Build APK in Android Studio
1. Open this folder in Android Studio (JDK 17 + Android SDK 35).
2. Wait for Gradle Sync to finish.
3. Click Build -> Build Bundle(s) / APK(s) -> Build APK(s).
4. Output APK: app/build/outputs/apk/debug/app-debug.apk

## Option 2: Automatic Cloud APK via GitHub Actions
1. Upload all files from this ZIP to a GitHub repository.
2. Open the Actions tab -> Build Brawl Stars Client APK -> Run workflow.
3. Download the compiled BrawlStarsClient-debug-apk artifact.