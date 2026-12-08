package com.akshayAshokCode.textrecognition.util;

import androidx.core.content.FileProvider;

/**
 * App-owned FileProvider for sharing exported audio files.
 *
 * A distinct subclass is needed so this declaration does not merge with (and
 * override) the image cropper library's own androidx FileProvider, which the
 * crop flow relies on.
 */
public class ExportFileProvider extends FileProvider {
}
