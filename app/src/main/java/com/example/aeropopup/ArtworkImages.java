package com.example.aeropopup;

import android.content.Context;
import android.graphics.ImageDecoder;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

final class ArtworkImages {
    static void copy(Context context, Uri source, File destination) throws IOException {
        Path directory = Files.createDirectories(destination.getParentFile().toPath());
        Path pending = directory.resolve(destination.getName() + ".tmp");
        try {
            try (InputStream input = context.getContentResolver().openInputStream(source)) {
                if (input == null) throw new IOException("Could not open the selected image");
                Files.copy(input, pending, StandardCopyOption.REPLACE_EXISTING);
            }
            decode(ImageDecoder.createSource(pending.toFile()));
            Files.move(pending, destination.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    static Drawable decode(ImageDecoder.Source input) throws IOException {
        return ImageDecoder.decodeDrawable(input, (decoder, info, ignored) -> {
            int width = info.getSize().getWidth();
            int height = info.getSize().getHeight();
            int longest = Math.max(width, height);
            if (longest > 640) {
                float ratio = 640f / longest;
                decoder.setTargetSize(Math.max(1, Math.round(width * ratio)),
                        Math.max(1, Math.round(height * ratio)));
            }
        });
    }
}
