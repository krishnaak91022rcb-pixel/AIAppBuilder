package com.aiappbuilder.mobile.data.github

/**
 * The workflow pushed into a user's repository so GitHub Actions can build the project. It fails when no APK exists.
 * Signing secrets (release) are read from GitHub Secrets only: KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD.
 */
object BuildWorkflowTemplate {
    const val PATH = ".github/workflows/aiappbuilder-user-build.yml"
    const val FILE_NAME = "aiappbuilder-user-build.yml"

    val YAML: String = """
name: AIAppBuilder user project build

on:
  workflow_dispatch:
    inputs:
      project_dir:
        description: "Folder with settings.gradle(.kts) ('.' = repository root)"
        required: false
        default: "."
      module:
        description: "Gradle app module"
        required: false
        default: "app"
      variant:
        description: "debug or release"
        required: false
        default: "debug"
      java_version:
        description: "JDK version"
        required: false
        default: "17"
      gradle_version:
        description: "Gradle version when the project has no wrapper"
        required: false
        default: "8.4"

permissions:
  contents: read

jobs:
  build:
    runs-on: ubuntu-latest
    timeout-minutes: 45
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: @{{ inputs.java_version }}
      - name: Detect Gradle launcher
        id: g
        working-directory: @{{ inputs.project_dir }}
        run: |
          if [ -f gradlew ]; then chmod +x gradlew; echo "cmd=./gradlew" >> "${'$'}GITHUB_OUTPUT"; echo "wrapper=true" >> "${'$'}GITHUB_OUTPUT"
          else echo "cmd=gradle" >> "${'$'}GITHUB_OUTPUT"; echo "wrapper=false" >> "${'$'}GITHUB_OUTPUT"; fi
      - uses: gradle/actions/setup-gradle@v4
        if: steps.g.outputs.wrapper == 'false'
        with:
          gradle-version: @{{ inputs.gradle_version }}
      - uses: gradle/actions/setup-gradle@v4
        if: steps.g.outputs.wrapper == 'true'
      - name: Build
        working-directory: @{{ inputs.project_dir }}
        env:
          KEYSTORE_BASE64: @{{ secrets.KEYSTORE_BASE64 }}
          KEYSTORE_PASSWORD: @{{ secrets.KEYSTORE_PASSWORD }}
          KEY_ALIAS: @{{ secrets.KEY_ALIAS }}
          KEY_PASSWORD: @{{ secrets.KEY_PASSWORD }}
        run: |
          if [ "@{{ inputs.variant }}" = "release" ]; then
            @{{ steps.g.outputs.cmd }} :@{{ inputs.module }}:assembleRelease --stacktrace --no-daemon
          else
            @{{ steps.g.outputs.cmd }} :@{{ inputs.module }}:assembleDebug --stacktrace --no-daemon
          fi
      - name: Verify an APK exists
        working-directory: @{{ inputs.project_dir }}
        run: |
          n=${'$'}(find . -path "*/build/outputs/apk/*" -name "*.apk" | wc -l)
          echo "APK files found: ${'$'}n"
          [ "${'$'}n" -gt 0 ] || { echo "No APK was generated"; exit 1; }
      - uses: actions/upload-artifact@v4
        with:
          name: apk-@{{ inputs.variant }}-run@{{ github.run_number }}
          path: @{{ inputs.project_dir }}/**/build/outputs/apk/**/*.apk
          if-no-files-found: error
          retention-days: 14
""".trimStart().replace("@{{", "\${{")
}
