package org.munika.assignment.data.db

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** Compares paths by file identity where possible, including aliases of reserved paths. */
internal fun sameFileLocation(first: Path, second: Path): Boolean {
    val firstPath = first.toAbsolutePath().normalize()
    val secondPath = second.toAbsolutePath().normalize()
    if (firstPath == secondPath) return true
    try {
        if (Files.isSameFile(first, second)) return true
    } catch (_: IOException) {
        // A catalog can reserve a path whose file is absent.
    }
    return resolveExistingAncestors(firstPath) == resolveExistingAncestors(secondPath)
}

private fun resolveExistingAncestors(path: Path): Path =
    try {
        path.toRealPath()
    } catch (_: IOException) {
        val parent = path.parent
        if (parent == null) path else resolveExistingAncestors(parent).resolve(path.fileName)
    }
