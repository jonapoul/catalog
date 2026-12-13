package dev.jonpoulton.catalog.gradle.internal

import dev.jonpoulton.catalog.gradle.GenerateResourcesTask
import dev.jonpoulton.catalog.gradle.internal.writer.ColorCatalogWriter
import dev.jonpoulton.catalog.gradle.internal.writer.DimenCatalogWriter
import dev.jonpoulton.catalog.gradle.internal.writer.DrawableCatalogWriter
import dev.jonpoulton.catalog.gradle.internal.writer.IntegerCatalogWriter
import dev.jonpoulton.catalog.gradle.internal.writer.PluralCatalogWriter
import dev.jonpoulton.catalog.gradle.internal.writer.StringArrayCatalogWriter
import dev.jonpoulton.catalog.gradle.internal.writer.StringCatalogWriter
import java.io.File

internal class Codegen(
  private val valueResourceParser: ValueResourceParser,
  private val drawableResourceParser: DrawableResourceParser,
  config: GenerateResourcesTask.TaskConfig,
) {
  private val resourceReducer = ResourceReducer()

  private val resourceWriterRegistry =
    mapOf(
      ResourceEntry.XmlItem.WithArgs.String::class to StringCatalogWriter(config),
      ResourceEntry.XmlItem.WithArgs.Plural::class to PluralCatalogWriter(config),
      ResourceEntry.XmlItem.StringArray::class to StringArrayCatalogWriter(config),
      ResourceEntry.XmlItem.Color::class to ColorCatalogWriter(config),
      ResourceEntry.XmlItem.Dimen::class to DimenCatalogWriter(config),
      ResourceEntry.XmlItem.Integer::class to IntegerCatalogWriter(config),
      ResourceEntry.Drawable::class to DrawableCatalogWriter(config),
    )

  fun start(sourceSetDirs: Set<File>, outputDir: File) {
    val errors = mutableListOf<String>()
    val resourceEntries =
      sourceSetDirs
        .asSequence()
        .flatMapIndexed { index, root ->
          root.walk().filterNot { it.isDirectory }.map { IndexedFile(index, root, it) }
        }
        // walk() follows the file system's order, which differs between OSes. Unqualified
        // folders like "values" go first, so their copy of each resource is kept
        .sortedWith(
          compareBy(
            { '-' in it.file.parentFile.name },
            { it.rootIndex },
            { it.file.relativeTo(it.root).invariantSeparatorsPath },
          ),
        )
        .flatMap { it.file.toResourceEntries(errors::add) }
        .distinctBy { it.name } // group by name to eliminate alternative resources
        .toList()

    val reducedEntries =
      resourceEntries
        .groupBy { it::class } // groups by type
        .map { it.value }
        .flatMap { groupedByType ->
          groupedByType.groupBy { it.name }.map { it.value }
        }
        .mapNotNull { resources ->
          try {
            resourceReducer.reduce(resources)
          } catch (e: IllegalArgumentException) {
            errors += e.message.orEmpty()
            null
          }
        }

    check(errors.isEmpty()) {
      errors.joinToString(prefix = "Found ${errors.size} invalid resources:\n", separator = "\n") {
        "  - $it"
      }
    }

    outputDir.mkdirs()

    reducedEntries
      .groupBy { it::class } // groups them back by type to write Kotlin files
      .forEach { (type, resources) ->
        @Suppress("UNCHECKED_CAST")
        resourceWriterRegistry[type]?.write(
          resources as List<Nothing>,
          outputDir,
        ) ?: error("Could not find resource writer for type $type")
      }
  }

  private fun File.toResourceEntries(onError: (String) -> Unit): Iterable<ResourceEntry> =
    when {
      parentFile.name.startsWith("values") && lowercaseExtension == "xml" ->
        valueResourceParser.parseFile(this, onError)
      parentFile.name.startsWith("drawable") -> toDrawableResourceEntry()?.let { listOf(it) }
      else -> null
    } ?: emptyList()

  private val File.lowercaseExtension: String
    get() = extension.lowercase()

  private val File.isValidBitmap: Boolean
    get() = parentFile.name.startsWith("drawable") && lowercaseExtension in VALID_BITMAP_EXTENSIONS

  private val File.is9PatchDrawable: Boolean
    get() = nameWithoutExtension.endsWith(".9") && lowercaseExtension == "png"

  private fun File.toDrawableResourceEntry(): ResourceEntry? =
    when {
      is9PatchDrawable ->
        ResourceEntry.Drawable(
          file = this,
          name = nameWithoutExtension.substringBeforeLast(".9"),
          type = NINE_PATCH,
        )

      isValidBitmap ->
        ResourceEntry.Drawable(
          file = this,
          name = nameWithoutExtension,
          type = BITMAP,
        )

      lowercaseExtension == "xml" -> drawableResourceParser.parseFile(this)

      else -> null
    }

  private class IndexedFile(val rootIndex: Int, val root: File, val file: File)

  private companion object {
    val VALID_BITMAP_EXTENSIONS =
      setOf(
        "gif",
        "jpeg",
        "jpg",
        "png",
        "webp",
      )
  }
}
