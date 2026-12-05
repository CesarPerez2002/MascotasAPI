package com.ucenm.mascotascrud;

import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.speech.tts.TextToSpeech;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import okhttp3.ResponseBody;

/** Detalle de la mascota: edición, borrado, imagen Base64, video MP4 y lectura en voz alta. */
public class DetalleActivity extends AppCompatActivity {

    private static final int CODIGO_EDITAR = 2;

    private Modelos.Mascota mascota;
    private ActivityResultLauncher<String> selectorImagen;
    private ActivityResultLauncher<String> selectorVideo;
    private ImageView vistaFoto;
    private ProgressBar cargando;

    private TextToSpeech voz;
    private boolean vozLista;
    private float velocidadVoz = 1.0f;
    private TextView textoVelocidad;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detalle);

        mascota = (Modelos.Mascota) getIntent().getSerializableExtra("mascota");
        if (mascota == null) {
            finish();
            return;
        }
        setTitle(mascota.nombre);

        vistaFoto = findViewById(R.id.detalleFoto);
        cargando = findViewById(R.id.detalleCargando);
        textoVelocidad = findViewById(R.id.textoVelocidad);

        selectorImagen = registerForActivityResult(
                new ActivityResultContracts.GetContent(), uri -> {
                    if (uri != null) {
                        subirImagen(uri);
                    }
                });
        selectorVideo = registerForActivityResult(
                new ActivityResultContracts.GetContent(), uri -> {
                    if (uri != null) {
                        subirVideo(uri);
                    }
                });

        findViewById(R.id.botonEditar).setOnClickListener(v -> {
            Intent intento = new Intent(this, FormularioActivity.class);
            intento.putExtra("mascota", mascota);
            startActivityForResult(intento, CODIGO_EDITAR);
        });

        findViewById(R.id.botonEliminar).setOnClickListener(v -> confirmarEliminacion());
        findViewById(R.id.botonSubirImagen).setOnClickListener(v -> selectorImagen.launch("image/*"));
        findViewById(R.id.botonSubirVideo).setOnClickListener(v -> selectorVideo.launch("video/*"));
        findViewById(R.id.botonVerVideo).setOnClickListener(v -> verVideo());

        findViewById(R.id.botonEliminarImagen).setOnClickListener(v ->
                borrarArchivo(Repositorio.eliminarImagen(this, mascota.id), "imagen"));
        findViewById(R.id.botonEliminarVideo).setOnClickListener(v ->
                borrarArchivo(Repositorio.eliminarVideo(this, mascota.id), "video"));

        configurarVoz();

        pintar();
        cargarImagen();
    }

    @Override
    protected void onDestroy() {
        if (voz != null) {
            voz.shutdown();
            voz = null;
        }
        super.onDestroy();
    }

    private void configurarVoz() {
        SeekBar control = findViewById(R.id.velocidadVoz);
        control.setMax(200);
        control.setProgress(100);
        actualizarEtiquetaVelocidad();
        control.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progreso, boolean delUsuario) {
                int paso = Math.max(50, Math.round(progreso / 25f) * 25);
                velocidadVoz = paso / 100f;
                actualizarEtiquetaVelocidad();
                if (delUsuario && voz != null) {
                    voz.setSpeechRate(velocidadVoz);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });

        findViewById(R.id.botonEscuchar).setOnClickListener(v -> hablarFicha());
        findViewById(R.id.botonDetenerLectura).setOnClickListener(v -> {
            if (voz != null) {
                voz.stop();
            }
        });

        voz = new TextToSpeech(this, estado -> {
            if (estado != TextToSpeech.SUCCESS) {
                vozLista = false;
                return;
            }
            int resultado = voz.setLanguage(new Locale("es", "HN"));
            if (resultado == TextToSpeech.LANG_NOT_SUPPORTED
                    || resultado == TextToSpeech.LANG_MISSING_DATA) {
                resultado = voz.setLanguage(Locale.forLanguageTag("es-ES"));
            }
            if (resultado == TextToSpeech.LANG_NOT_SUPPORTED
                    || resultado == TextToSpeech.LANG_MISSING_DATA) {
                voz.setLanguage(Locale.forLanguageTag("es"));
            }
            voz.setSpeechRate(velocidadVoz);
            // Aunque no haya datos en español, el motor puede leer con el idioma por defecto.
            vozLista = true;
        });
    }

    private void actualizarEtiquetaVelocidad() {
        textoVelocidad.setText(getString(
                R.string.velocidad_lectura, String.format(Locale.US, "%.2f", velocidadVoz)));
    }

    private void hablarFicha() {
        if (voz == null || !vozLista) {
            Toast.makeText(this, R.string.voz_no_disponible, Toast.LENGTH_SHORT).show();
            return;
        }
        if (mascota == null) {
            return;
        }
        voz.setSpeechRate(velocidadVoz);
        String ficha = getString(R.string.ficha_voz,
                mascota.nombre,
                obtenerEspecie(),
                mascota.raza,
                mascota.edadMeses,
                Utilidades.sexo(mascota.sexo),
                Utilidades.tamano(mascota.tamano),
                mascota.vacunada ? "vacunada" : "sin vacunar",
                mascota.esterilizada ? "esterilizada" : "sin esterilizar",
                Utilidades.estado(mascota.estado),
                mascota.historia);
        voz.speak(ficha, TextToSpeech.QUEUE_FLUSH, null, "ficha_" + mascota.id);
    }

    private String obtenerEspecie() {
        if (mascota.especie != null && !mascota.especie.trim().isEmpty()) {
            return mascota.especie;
        }
        switch (mascota.especieId) {
            case 1:
                return "perro";
            case 2:
                return "gato";
            default:
                return "mascota";
        }
    }

    private void pintar() {
        ((TextView) findViewById(R.id.detalleNombre)).setText(mascota.nombre);
        ((TextView) findViewById(R.id.detalleEspecie)).setText("Especie: " + obtenerEspecie());
        ((TextView) findViewById(R.id.detalleRaza)).setText("Raza: " + mascota.raza);
        ((TextView) findViewById(R.id.detalleEdad)).setText("Edad: " + mascota.edadMeses + " meses");
        ((TextView) findViewById(R.id.detalleSexo)).setText("Sexo: " + Utilidades.sexo(mascota.sexo));
        ((TextView) findViewById(R.id.detalleTamano)).setText("Tamaño: " + Utilidades.tamano(mascota.tamano));
        ((TextView) findViewById(R.id.detalleVacunada)).setText(
                "Vacunada: " + (mascota.vacunada ? "Sí" : "No"));
        ((TextView) findViewById(R.id.detalleEsterilizada)).setText(
                "Esterilizada: " + (mascota.esterilizada ? "Sí" : "No"));
        ((TextView) findViewById(R.id.detalleEstado)).setText(
                "Estado: " + Utilidades.estado(mascota.estado));
        ((TextView) findViewById(R.id.detalleHistoria)).setText(mascota.historia);
    }

    private void cargarImagen() {
        Repositorio.ejecutar(Repositorio.obtenerImagen(this, mascota.id),
                new Repositorio.Resultado<ResponseBody>() {
                    @Override
                    public void exito(ResponseBody cuerpo) {
                        try (InputStream entrada = cuerpo.byteStream()) {
                            Bitmap bitmap = BitmapFactory.decodeStream(entrada);
                            if (bitmap != null) {
                                vistaFoto.setImageBitmap(bitmap);
                            }
                        } catch (IOException ignorado) {
                        }
                    }

                    @Override
                    public void error(String mensaje, boolean reintentar) {
                        // Sin fotografía: se conserva la imagen placeholder.
                    }
                });
    }

    private void subirImagen(Uri uri) {
        byte[] bytes = leerBytes(uri);
        if (bytes == null || bytes.length == 0) {
            Toast.makeText(this, "No se pudo leer la imagen.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (bytes.length > 5 * 1024 * 1024) {
            Toast.makeText(this, "La imagen no puede superar los 5 MB.", Toast.LENGTH_LONG).show();
            return;
        }

        String tipo = getContentResolver().getType(uri);
        String extension;
        if (tipo != null && tipo.contains("png")) {
            extension = "png";
        } else if (tipo != null && tipo.contains("webp")) {
            extension = "webp";
        } else {
            extension = "jpg";
        }

        String base64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP);
        cargando.setVisibility(View.VISIBLE);
        Repositorio.ejecutar(Repositorio.subirImagen(this, mascota.id, "foto." + extension, base64),
                new Repositorio.Resultado<Void>() {
                    @Override
                    public void exito(Void datos) {
                        cargando.setVisibility(View.GONE);
                        Toast.makeText(DetalleActivity.this, "Imagen guardada.", Toast.LENGTH_SHORT).show();
                        recargar();
                    }

                    @Override
                    public void error(String mensaje, boolean reintentar) {
                        cargando.setVisibility(View.GONE);
                        Toast.makeText(DetalleActivity.this, mensaje, Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void subirVideo(Uri uri) {
        byte[] bytes = leerBytes(uri);
        if (bytes == null || bytes.length == 0) {
            Toast.makeText(this, "No se pudo leer el video.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (bytes.length > 30 * 1024 * 1024) {
            Toast.makeText(this, "El video no puede superar los 30 MB.", Toast.LENGTH_LONG).show();
            return;
        }

        String nombre = nombreArchivo(uri);
        RequestBody cuerpo = RequestBody.create(bytes, MediaType.parse("video/mp4"));
        MultipartBody.Part parte = MultipartBody.Part.createFormData("archivo", nombre, cuerpo);

        cargando.setVisibility(View.VISIBLE);
        Repositorio.ejecutar(Repositorio.subirVideo(this, mascota.id, parte),
                new Repositorio.Resultado<Void>() {
                    @Override
                    public void exito(Void datos) {
                        cargando.setVisibility(View.GONE);
                        Toast.makeText(DetalleActivity.this, "Video guardado.", Toast.LENGTH_SHORT).show();
                        recargar();
                    }

                    @Override
                    public void error(String mensaje, boolean reintentar) {
                        cargando.setVisibility(View.GONE);
                        Toast.makeText(DetalleActivity.this, mensaje, Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void borrarArchivo(retrofit2.Call<Void> peticion, String nombre) {
        Repositorio.ejecutar(peticion, new Repositorio.Resultado<Void>() {
            @Override
            public void exito(Void datos) {
                Toast.makeText(DetalleActivity.this, nombre + " eliminado.", Toast.LENGTH_SHORT).show();
                recargar();
            }

            @Override
            public void error(String mensaje, boolean reintentar) {
                Toast.makeText(DetalleActivity.this, mensaje, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void verVideo() {
        String url = ApiClient.baseUrl(this) + "api/Mascotas/" + mascota.id + "/video";

        FrameLayout contenedor = new FrameLayout(this);
        VideoView reproductor = new VideoView(this);
        int altura = (int) (320 * getResources().getDisplayMetrics().density);
        reproductor.setLayoutParams(new FrameLayout.LayoutParams(
                android.view.WindowManager.LayoutParams.MATCH_PARENT, altura));
        contenedor.addView(reproductor);

        MediaController controles = new MediaController(this);
        controles.setAnchorView(reproductor);
        reproductor.setMediaController(controles);
        reproductor.setVideoURI(Uri.parse(url));

        AlertDialog dialogo = new AlertDialog.Builder(this)
                .setTitle(R.string.ver_video)
                .setView(contenedor)
                .setPositiveButton(R.string.cerrar, null)
                .create();

        reproductor.setOnPreparedListener(media -> reproductor.start());
        reproductor.setOnErrorListener((media, que, extra) -> {
            Toast.makeText(this, R.string.video_no_disponible, Toast.LENGTH_LONG).show();
            return true;
        });
        dialogo.setOnDismissListener(d -> reproductor.stopPlayback());
        dialogo.show();

        if (dialogo.getWindow() != null) {
            dialogo.getWindow().setLayout(
                    android.view.WindowManager.LayoutParams.MATCH_PARENT,
                    android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private void confirmarEliminacion() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.eliminar)
                .setMessage(R.string.confirmar_eliminar)
                .setNegativeButton(R.string.cancelar, null)
                .setPositiveButton(R.string.eliminar, (dialogo, cual) -> {
                    Repositorio.ejecutar(Repositorio.eliminar(this, mascota.id),
                            new Repositorio.Resultado<Void>() {
                                @Override
                                public void exito(Void datos) {
                                    Toast.makeText(DetalleActivity.this, "Mascota eliminada.",
                                            Toast.LENGTH_SHORT).show();
                                    setResult(RESULT_OK);
                                    finish();
                                }

                                @Override
                                public void error(String mensaje, boolean reintentar) {
                                    Toast.makeText(DetalleActivity.this, mensaje,
                                            Toast.LENGTH_LONG).show();
                                }
                            });
                })
                .show();
    }

    private void recargar() {
        Repositorio.ejecutar(Repositorio.detalle(this, mascota.id),
                new Repositorio.Resultado<Modelos.Mascota>() {
                    @Override
                    public void exito(Modelos.Mascota datos) {
                        if (datos != null) {
                            mascota = datos;
                            pintar();
                            cargarImagen();
                        }
                    }

                    @Override
                    public void error(String mensaje, boolean reintentar) {
                    }
                });
    }

    private byte[] leerBytes(Uri uri) {
        try (InputStream entrada = getContentResolver().openInputStream(uri)) {
            if (entrada == null) {
                return null;
            }
            ByteArrayOutputStream salida = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            int leidos;
            while ((leidos = entrada.read(buffer)) != -1) {
                salida.write(buffer, 0, leidos);
            }
            return salida.toByteArray();
        } catch (IOException error) {
            return null;
        }
    }

    private String nombreArchivo(Uri uri) {
        String nombre = "video.mp4";
        ContentResolver resolver = getContentResolver();
        try (Cursor cursor = resolver.query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int indice = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (indice >= 0 && cursor.getString(indice) != null) {
                    nombre = cursor.getString(indice);
                }
            }
        } catch (Exception ignorado) {
        }
        return nombre;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == CODIGO_EDITAR && resultCode == RESULT_OK) {
            recargar();
        }
    }
}
