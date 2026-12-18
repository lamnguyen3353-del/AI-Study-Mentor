<div align="center">
<img width="1200" height="475" alt="GHBanner" src="https://ai.google.dev/static/site-assets/images/share-ais-513315318.png" />
</div>

# Run and deploy your AI Studio app

This contains everything you need to run your app locally.

View your app in AI Studio: https://ai.studio/apps/8a7b9034-7e31-4388-900f-e09bacef47fa

## Run Locally

**Prerequisites:**  [Android Studio](https://developer.android.com/studio)


1. Open Android Studio
2. Select **Open** and choose the directory containing this project
3. Allow Android Studio to fix any incompatibilities as it imports the project.
4. Create a file named `.env` in the project directory and set `GEMINI_API_KEY` in that file to your Gemini API key (see `.env.example` for an example)
5. Remove this line from the app's `build.gradle.kts` file: `signingConfig = signingConfigs.getByName("debugConfig")`
6. Run the app on an emulator or physical device
7. If you have already published your app in AI Studio, please [request upload key reset](https://support.google.com/googleplay/android-
8. developer/answer/9842756#zippy=%2Crequest-an-upload-key-reset) in Google Play Console.


## UI Screens & Manual QA Verification

- **Verified by:** AnhSun
- **Core flows checked:**
  - Google Sign-In & optional PIN lock (TC01–TC04)
  - Ask screen (text & photo upload, Final Answer first, Daily AI Allowance meter) (TC05–TC06)
  - Answer cache & abuse filter (TC07–TC08)
  - Library, offline queue, practice quizzes, and progress dashboard (TC09–TC12)
