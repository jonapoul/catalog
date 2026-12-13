package dev.jonpoulton.catalog.gradle

import assertk.assertThat
import blueprint.test.DEFAULT_REPOSITORIES_KTS
import blueprint.test.buildGradleKts
import blueprint.test.buildsSuccessfully
import blueprint.test.settingsGradleKts
import blueprint.test.taskHadResult
import blueprint.test.taskSucceeded
import blueprint.test.withArguments
import blueprint.test.withConfigurationCache
import dev.jonpoulton.catalog.gradle.test.ANDROID_TASK_NAME
import dev.jonpoulton.catalog.gradle.test.COMPILE_SDK
import dev.jonpoulton.catalog.gradle.test.CatalogScenarioTest
import dev.jonpoulton.catalog.gradle.test.RequiresAndroidSdk
import dev.jonpoulton.catalog.gradle.test.androidGradleProperties
import dev.jonpoulton.catalog.gradle.test.androidLocalProperties
import dev.jonpoulton.catalog.gradle.test.androidStringsXml
import java.io.File
import kotlin.test.Test
import org.gradle.testkit.runner.TaskOutcome.FROM_CACHE
import org.junit.jupiter.api.io.TempDir

@RequiresAndroidSdk
class RelocatableCacheScenario : CatalogScenarioTest() {
  @TempDir lateinit var otherDir: File
  @TempDir lateinit var cacheDir: File

  override val fileTree = fileTree {
    settingsGradleKts(
      DEFAULT_REPOSITORIES_KTS +
        """
        buildCache {
          local { directory = file(providers.gradleProperty("testCacheDir").get()) }
        }
        """
          .trimIndent(),
    )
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
      """
      <resources>
        <string name="app_name">Hello World</string>
      </resources>
      """
        .trimIndent(),
    )
  }

  @Test
  fun `restores from cache after moving the project`() = runScenario {
    val args =
      arrayOf(ANDROID_TASK_NAME, "--build-cache", "-PtestCacheDir=$cacheDir", "--stacktrace")

    assertThat(runner)
      .withConfigurationCache()
      .withArguments(*args)
      .buildsSuccessfully()
      .taskSucceeded(ANDROID_TASK_NAME)

    rootDir.copyRecursively(otherDir)
    otherDir.resolve("build").deleteRecursively()
    otherDir.resolve(".gradle").deleteRecursively()

    assertThat(defaultRunner().withProjectDir(otherDir))
      .withConfigurationCache()
      .withArguments(*args)
      .buildsSuccessfully()
      .taskHadResult(ANDROID_TASK_NAME, FROM_CACHE)
  }
}
