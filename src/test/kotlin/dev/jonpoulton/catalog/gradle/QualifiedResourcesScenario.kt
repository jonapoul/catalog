package dev.jonpoulton.catalog.gradle

import assertk.assertThat
import blueprint.test.buildGradleKts
import blueprint.test.buildsSuccessfully
import blueprint.test.contentContains
import blueprint.test.settingsGradleKts
import blueprint.test.taskSucceeded
import dev.jonpoulton.catalog.gradle.test.ANDROID_TASK_NAME
import dev.jonpoulton.catalog.gradle.test.COMPILE_SDK
import dev.jonpoulton.catalog.gradle.test.CatalogScenarioTest
import dev.jonpoulton.catalog.gradle.test.RequiresAndroidSdk
import dev.jonpoulton.catalog.gradle.test.androidGradleProperties
import dev.jonpoulton.catalog.gradle.test.androidLocalProperties
import dev.jonpoulton.catalog.gradle.test.androidStringsXml
import dev.jonpoulton.catalog.gradle.test.assertThatCatalogTask
import dev.jonpoulton.catalog.gradle.test.generatedFile
import kotlin.test.Test

@RequiresAndroidSdk
class QualifiedResourcesScenario : CatalogScenarioTest() {
  override val fileTree = fileTree {
    settingsGradleKts()
    androidLocalProperties()
    androidGradleProperties()

    buildGradleKts(
      """
      plugins {
        id("com.android.library")
        id("dev.jonpoulton.catalog")
      }

      android {
        namespace = "a.b.c"
        compileSdk = $COMPILE_SDK
      }
      """
        .trimIndent(),
    )

    androidStringsXml(
      $$"""
      <resources>
        <string name="greeting">Hello %1$s</string>
      </resources>
      """
        .trimIndent(),
    )

    // The arg type differs from values/ on purpose, so the generated signature shows which copy
    // was kept. "values-de/" also sorts before "values/" by plain path, which a naive sort would
    // pick
    ("src" / "main" / "res" / "values-de" / "strings.xml")(
      $$"""
      <resources>
        <string name="greeting">Hallo %1$d</string>
      </resources>
      """
        .trimIndent(),
    )
  }

  @Test
  fun `uses the unqualified copy of a resource`() = runScenario {
    assertThatCatalogTask(ANDROID_TASK_NAME).buildsSuccessfully().taskSucceeded(ANDROID_TASK_NAME)

    assertThat(generatedFile("kotlin/catalogMain/a/b/c/Strings.kt"))
      .contentContains(
        "public fun greeting(string1: String): String = stringResource(R.string.greeting, string1)",
      )
  }
}
