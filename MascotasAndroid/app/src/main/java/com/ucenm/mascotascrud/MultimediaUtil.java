package com.ucenm.mascotascrud;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.Base64;

import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Utilidades para foto/video: archivos temporales, reducción JPEG y Base64. */
final class MultimediaUtil {

    private static final String PREFIJO = "mascota_";
    private static final int LADO_MAXIMO = 1600;
    private static final int CALIDAD = 80;
    private static final long MAX_IMAGEN = 5L * 1024 * 1024;
    private static final long MAX_VIDEO = 30L * 1024 * 1024;

    private MultimediaUtil() {
    }

    static File crearTemporalImagen(Context contexto) throws IOException {
        return File.createTempFile(PREFIJO, ".jpg", contexto.getCacheDir());
    }

    static File crearTemporalVideo(Context contexto) throws IOException {
        return File.createTempFile(PREFIJO, ".mp4", contexto.getCacheDir());
    }

    static Uri uriParaArchivo(Context contexto, File archivo) {
        return FileProvider.getUriForFile(
                contexto, contexto.getPackageName() + ".fileprovider", archivo);
    }

    static boolean tienePermisoCamara(Context contexto) {
        return ContextCompat.checkSelfPermission(contexto, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Copia el contenido de un Uri (Photo Picker / OpenDocument) a un archivo temporal. */
    static void copiarUriAArchivo(Context contexto, Uri uri, File destino) throws IOException {
        try (InputStream entrada = contexto.getContentResolver().openInputStream(uri)) {
            if (entrada == null) {
                throw new IOException("No se pudo abrir el archivo seleccionado.");
            }
            try (OutputStream salida = new FileOutputStream(destino)) {
                byte[] buffer = new byte[16 * 1024];
                int leidos;
                while ((leidos = entrada.read(buffer)) != -1) {
                    salida.write(buffer, 0, leidos);
                }
                salida.flush();
            }
        }
    }

    /**
     * Decodifica la imagen, la reduce a 1600 px como máximo y la guarda como JPEG.
     * Así el Base64 posterior cabe siempre en el límite de 5 MB de la API.
     */
    static File reducirImagen(Context contexto, Uri uri, File destino) throws IOException {
        BitmapFactory.Options bordes = new BitmapFactory.Options();
        bordes.inJustDecodeBounds = true;
        try (InputStream entrada = contexto.getContentResolver().openInputStream(uri)) {
            if (entrada == null) {
                throw new IOException("No se pudo leer la imagen seleccionada.");
            }
            BitmapFactory.decodeStream(entrada, null, bordes);
        }

        BitmapFactory.Options opciones = new BitmapFactory.Options();
        opciones.inSampleSize = calcularMuestra(bordes.outWidth, bordes.outHeight);

        Bitmap original;
        try (InputStream entrada = contexto.getContentResolver().openInputStream(uri)) {
            if (entrada == null) {
                throw new IOException("No se pudo leer la imagen seleccionada.");
            }
            original = BitmapFactory.decodeStream(entrada, null, opciones);
        }
        if (original == null) {
            throw new IOException("No se pudo decodificar la imagen seleccionada.");
        }

        try {
            float escala = Math.min(1f,
                    (float) LADO_MAXIMO / Math.max(original.getWidth(), original.getHeight()));
            Bitmap imagen = escala >= 1f
                    ? original
                    : Bitmap.createScaledBitmap(
                    original,
                    Math.max(1, Math.round(original.getWidth() * escala)),
                    Math.max(1, Math.round(original.getHeight() * escala)),
                    true);

            try {
                ByteArrayOutputStream salida = new ByteArrayOutputStream();
                if (!imagen.compress(Bitmap.CompressFormat.JPEG, CALIDAD, salida)) {
                    throw new IOException("No se pudo comprimir la imagen.");
                }
                byte[] bytes = salida.toByteArray();
                if (bytes.length > MAX_IMAGEN) {
                    throw new IOException("La imagen reducida supera los 5 MB permitidos.");
                }
                try (OutputStream archivo = new FileOutputStream(destino)) {
                    archivo.write(bytes);
                    archivo.flush();
                }
            } finally {
                if (imagen != original) {
                    imagen.recycle();
                }
            }
            return destino;
        } finally {
            original.recycle();
        }
    }

    /** Convierte el archivo ya reducido a Base64 sin saltos de línea. */
    static String aBase64(File archivo) throws IOException {
        if (archivo.length() > MAX_IMAGEN) {
            throw new IOException("La imagen supera los 5 MB permitidos.");
        }
        ByteArrayOutputStream salida = new ByteArrayOutputStream((int) archivo.length());
        try (InputStream entrada = new FileInputStream(archivo)) {
            byte[] buffer = new byte[16 * 1024];
            int leidos;
            while ((leidos = entrada.read(buffer)) != -1) {
                salida.write(buffer, 0, leidos);
            }
        }
        return Base64.encodeToString(salida.toByteArray(), Base64.NO_WRAP);
    }

    static byte[] leerBytes(Context contexto, Uri uri) throws IOException {
        try (InputStream entrada = contexto.getContentResolver().openInputStream(uri)) {
            if (entrada == null) {
                throw new IOException("No se pudo leer el archivo seleccionado.");
            }
            ByteArrayOutputStream salida = new ByteArrayOutputStream();
            byte[] buffer = new byte[16 * 1024];
            int leidos;
            while ((leidos = entrada.read(buffer)) != -1) {
                salida.write(buffer, 0, leidos);
            }
            return salida.toByteArray();
        }
    }

    static long maxVideoBytes() {
        return MAX_VIDEO;
    }

    static String nombreArchivo(Context contexto, Uri uri) {
        String nombre = "video.mp4";
        try (Cursor cursor = contexto.getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int indice = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (indice >= 0 && cursor.getString(indice) != null) {
                    nombre = cursor.getString(indice);
                }
            }
        } catch (Exception ignorado) {
            // Se conserva el nombre por defecto.
        }
        return nombre;
    }

    static void limpiarTemporales(Context contexto) {
        File[] archivos = contexto.getCacheDir().listFiles();
        if (archivos == null) {
            return;
        }
        for (File archivo : archivos) {
            if (archivo.getName().startsWith(PREFIJO) && archivo.isFile()) {
                archivo.delete();
            }
        }
    }

    private static int calcularMuestra(int ancho, int alto) {
        int muestra = 1;
        int mayor = Math.max(ancho, alto);
        while (mayor / 2 >= LADO_MAXIMO) {
            muestra *= 2;
            mayor /= 2;
        }
        return muestra;
    }
}
