package com.ucenm.mascotascrud;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;

/** Formulario de creación y edición, con foto/video opcional y validación. */
public class FormularioActivity extends AppCompatActivity {

    private EditText campoNombre;
    private EditText campoRaza;
    private EditText campoEdad;
    private EditText campoHistoria;
    private Spinner campoEspecie;
    private Spinner campoSexo;
    private Spinner campoTamano;
    private Spinner campoEstado;
    private CheckBox checkVacunada;
    private CheckBox checkEsterilizada;
    private ProgressBar formCargando;
    private ImageView vistaFoto;
    private TextView textoArchivos;

    private final List<Modelos.Especie> especies = new ArrayList<>();
    private Modelos.Mascota original;
    private int especiePrevista = 0;

    private File archivoFoto;
    private File archivoVideo;
    private Runnable accionCamaraPendiente;

    private final ExecutorService tareas = Executors.newSingleThreadExecutor();
    private final Handler principal = new Handler(Looper.getMainLooper());

    private ActivityResultLauncher<String> permisoCamara;
    private ActivityResultLauncher<Uri> tomarFoto;
    private ActivityResultLauncher<Uri> grabarVideo;
    private ActivityResultLauncher<Intent> elegirFoto;
    private ActivityResultLauncher<Intent> elegirVideo;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_formulario);

        campoNombre = findViewById(R.id.campoNombre);
        campoRaza = findViewById(R.id.campoRaza);
        campoEdad = findViewById(R.id.campoEdad);
        campoHistoria = findViewById(R.id.campoHistoria);
        campoEspecie = findViewById(R.id.campoEspecie);
        campoSexo = findViewById(R.id.campoSexo);
        campoTamano = findViewById(R.id.campoTamano);
        campoEstado = findViewById(R.id.campoEstado);
        checkVacunada = findViewById(R.id.checkVacunada);
        checkEsterilizada = findViewById(R.id.checkEsterilizada);
        formCargando = findViewById(R.id.formCargando);
        vistaFoto = findViewById(R.id.vistaFotoFormulario);
        textoArchivos = findViewById(R.id.textoArchivos);

        original = (Modelos.Mascota) getIntent().getSerializableExtra("mascota");
        setTitle(original == null ? R.string.titulo_nueva : R.string.titulo_editar);

        if (original != null) {
            especiePrevista = original.especieId;
            campoNombre.setText(original.nombre);
            campoRaza.setText(original.raza);
            campoEdad.setText(String.valueOf(original.edadMeses));
            campoHistoria.setText(original.historia);
            campoSexo.setSelection(original.sexo);
            campoTamano.setSelection(original.tamano);
            campoEstado.setSelection(original.estado);
            checkVacunada.setChecked(original.vacunada);
            checkEsterilizada.setChecked(original.esterilizada);
        }

        registrarResultados();

        findViewById(R.id.botonTomarFoto).setOnClickListener(v -> iniciarCamara(() -> {
            try {
                archivoFoto = MultimediaUtil.crearTemporalImagen(this);
                tomarFoto.launch(MultimediaUtil.uriParaArchivo(this, archivoFoto));
            } catch (IOException error) {
                Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
            }
        }));

        findViewById(R.id.botonElegirFoto).setOnClickListener(v ->
                elegirFoto.launch(intentArchivo("image/*")));

        findViewById(R.id.botonGrabarVideo).setOnClickListener(v -> iniciarCamara(() -> {
            try {
                archivoVideo = MultimediaUtil.crearTemporalVideo(this);
                grabarVideo.launch(MultimediaUtil.uriParaArchivo(this, archivoVideo));
            } catch (IOException error) {
                Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
            }
        }));

        findViewById(R.id.botonElegirVideo).setOnClickListener(v ->
                elegirVideo.launch(intentArchivo("video/*")));

        cargarEspecies();

        findViewById(R.id.botonGuardar).setOnClickListener(v -> guardar());
        findViewById(R.id.botonCancelar).setOnClickListener(v -> finish());
    }

    @Override
    protected void onDestroy() {
        tareas.shutdownNow();
        MultimediaUtil.limpiarTemporales(this);
        super.onDestroy();
    }

    private void registrarResultados() {
        permisoCamara = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), concedido -> {
                    if (concedido && accionCamaraPendiente != null) {
                        accionCamaraPendiente.run();
                    } else if (!concedido) {
                        Toast.makeText(this, R.string.permiso_camera_denegado,
                                Toast.LENGTH_LONG).show();
                    }
                    accionCamaraPendiente = null;
                });

        tomarFoto = registerForActivityResult(
                new ActivityResultContracts.TakePicture(), exito -> {
                    if (exito && archivoFoto != null) {
                        vistaFoto.setImageURI(Uri.fromFile(archivoFoto));
                        textoArchivos.setText(R.string.foto_lista);
                    }
                });

        grabarVideo = registerForActivityResult(
                new ActivityResultContracts.TakeVideo(), uri -> {
                    if (archivoVideo != null && archivoVideo.length() > 0) {
                        textoArchivos.setText(R.string.video_listo);
                    }
                });

        elegirFoto = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), resultado -> {
                    if (resultado.getResultCode() == RESULT_OK
                            && resultado.getData() != null
                            && resultado.getData().getData() != null) {
                        prepararFoto(resultado.getData().getData());
                    }
                });

        elegirVideo = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), resultado -> {
                    if (resultado.getResultCode() == RESULT_OK
                            && resultado.getData() != null
                            && resultado.getData().getData() != null) {
                        prepararVideo(resultado.getData().getData());
                    }
                });
    }

    private Intent intentArchivo(String mime) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(mime);
        for (String paquete : new String[]{"com.google.android.documentsui", "com.android.documentsui"}) {
            try {
                getPackageManager().getPackageInfo(paquete, 0);
                intent.setPackage(paquete);
                break;
            } catch (PackageManager.NameNotFoundException ignorado) {
                // Se prueba el siguiente paquete.
            }
        }
        return intent;
    }

    private void iniciarCamara(Runnable accion) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            accion.run();
        } else {
            accionCamaraPendiente = accion;
            permisoCamara.launch(Manifest.permission.CAMERA);
        }
    }

    private void prepararFoto(Uri uri) {
        textoArchivos.setText(R.string.archivo_preparando);
        findViewById(R.id.botonGuardar).setEnabled(false);
        tareas.execute(() -> {
            try {
                File destino = MultimediaUtil.crearTemporalImagen(this);
                MultimediaUtil.reducirImagen(this, uri, destino);
                principal.post(() -> {
                    archivoFoto = destino;
                    vistaFoto.setImageURI(Uri.fromFile(destino));
                    textoArchivos.setText(R.string.foto_lista);
                    findViewById(R.id.botonGuardar).setEnabled(true);
                });
            } catch (Exception error) {
                principal.post(() -> {
                    textoArchivos.setText("");
                    findViewById(R.id.botonGuardar).setEnabled(true);
                    Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void prepararVideo(Uri uri) {
        textoArchivos.setText(R.string.archivo_preparando);
        findViewById(R.id.botonGuardar).setEnabled(false);
        tareas.execute(() -> {
            try {
                File destino = MultimediaUtil.crearTemporalVideo(this);
                MultimediaUtil.copiarUriAArchivo(this, uri, destino);
                if (destino.length() > MultimediaUtil.maxVideoBytes()) {
                    throw new IOException("El video no puede superar los 30 MB.");
                }
                principal.post(() -> {
                    archivoVideo = destino;
                    textoArchivos.setText(R.string.video_listo);
                    findViewById(R.id.botonGuardar).setEnabled(true);
                });
            } catch (Exception error) {
                principal.post(() -> {
                    textoArchivos.setText("");
                    findViewById(R.id.botonGuardar).setEnabled(true);
                    Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void cargarEspecies() {
        Repositorio.ejecutar(Repositorio.especies(this), new Repositorio.Resultado<List<Modelos.Especie>>() {
            @Override
            public void exito(List<Modelos.Especie> datos) {
                especies.clear();
                List<String> opciones = new ArrayList<>();
                opciones.add(getString(R.string.seleccione_especie));
                if (datos != null) {
                    for (Modelos.Especie especie : datos) {
                        especies.add(especie);
                        opciones.add(especie.nombre);
                    }
                }
                ArrayAdapter<String> adaptador = new ArrayAdapter<>(
                        FormularioActivity.this,
                        android.R.layout.simple_spinner_item,
                        opciones);
                adaptador.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                campoEspecie.setAdapter(adaptador);
                if (especiePrevista > 0) {
                    for (int i = 0; i < especies.size(); i++) {
                        if (especies.get(i).id == especiePrevista) {
                            campoEspecie.setSelection(i + 1);
                            break;
                        }
                    }
                }
            }

            @Override
            public void error(String mensaje, boolean reintentar) {
                Toast.makeText(FormularioActivity.this, mensaje, Toast.LENGTH_LONG).show();
            }
        });
    }

    private boolean validar() {
        if (campoNombre.getText().toString().trim().isEmpty()) {
            campoNombre.setError(getString(R.string.datos_invalidos));
            return false;
        }
        if (campoEspecie.getSelectedItemPosition() <= 0) {
            Toast.makeText(this, "Seleccione una especie.", Toast.LENGTH_SHORT).show();
            return false;
        }
        if (campoHistoria.getText().toString().trim().isEmpty()) {
            campoHistoria.setError(getString(R.string.datos_invalidos));
            return false;
        }
        String textoEdad = campoEdad.getText().toString().trim();
        if (!textoEdad.isEmpty()) {
            try {
                int edad = Integer.parseInt(textoEdad);
                if (edad < 0 || edad > 300) {
                    campoEdad.setError("La edad debe estar entre 0 y 300 meses.");
                    return false;
                }
            } catch (NumberFormatException error) {
                campoEdad.setError("Edad no válida.");
                return false;
            }
        }
        return true;
    }

    private int especieSeleccionada() {
        int posicion = campoEspecie.getSelectedItemPosition();
        return posicion <= 0 ? 0 : especies.get(posicion - 1).id;
    }

    private int edad() {
        String texto = campoEdad.getText().toString().trim();
        return texto.isEmpty() ? 0 : Integer.parseInt(texto);
    }

    private void guardar() {
        if (!validar()) {
            return;
        }

        String nombre = campoNombre.getText().toString().trim();
        String raza = campoRaza.getText().toString().trim();
        String historia = campoHistoria.getText().toString().trim();
        int especieId = especieSeleccionada();
        int sexo = campoSexo.getSelectedItemPosition();
        int tamano = campoTamano.getSelectedItemPosition();
        boolean vacunada = checkVacunada.isChecked();
        boolean esterilizada = checkEsterilizada.isChecked();

        findViewById(R.id.botonGuardar).setEnabled(false);
        formCargando.setVisibility(View.VISIBLE);

        if (original == null) {
            Modelos.CrearMascota datos = new Modelos.CrearMascota();
            datos.nombre = nombre;
            datos.especieId = especieId;
            datos.raza = raza.isEmpty() ? "Mestizo" : raza;
            datos.edadMeses = edad();
            datos.sexo = sexo;
            datos.tamano = tamano;
            datos.vacunada = vacunada;
            datos.esterilizada = esterilizada;
            datos.historia = historia;

            Repositorio.ejecutar(Repositorio.crear(this, datos), new Repositorio.Resultado<Modelos.Mascota>() {
                @Override
                public void exito(Modelos.Mascota creada) {
                    subirMultimedia(creada.id, FormularioActivity.this::terminarBien);
                }

                @Override
                public void error(String mensaje, boolean reintentar) {
                    fallo(mensaje);
                }
            });
        } else {
            Modelos.ActualizarMascota datos = new Modelos.ActualizarMascota();
            datos.nombre = nombre;
            datos.especieId = especieId;
            datos.raza = raza.isEmpty() ? "Mestizo" : raza;
            datos.edadMeses = edad();
            datos.sexo = sexo;
            datos.tamano = tamano;
            datos.vacunada = vacunada;
            datos.esterilizada = esterilizada;
            datos.historia = historia;
            datos.estado = campoEstado.getSelectedItemPosition();

            Repositorio.ejecutar(Repositorio.editar(this, original.id, datos),
                    new Repositorio.Resultado<Void>() {
                        @Override
                        public void exito(Void datos) {
                            subirMultimedia(original.id, FormularioActivity.this::terminarBien);
                        }

                        @Override
                        public void error(String mensaje, boolean reintentar) {
                            fallo(mensaje);
                        }
                    });
        }
    }

    private void subirMultimedia(int id, Runnable alFinalizar) {
        if (archivoFoto == null && archivoVideo == null) {
            alFinalizar.run();
            return;
        }
        textoArchivos.setText(R.string.archivos_subiendo);
        subirFoto(id, () -> subirVideo(id, alFinalizar));
    }

    private void subirFoto(int id, Runnable alFinalizar) {
        if (archivoFoto == null) {
            alFinalizar.run();
            return;
        }
        File foto = archivoFoto;
        tareas.execute(() -> {
            try {
                String base64 = MultimediaUtil.aBase64(foto);
                principal.post(() -> Repositorio.ejecutar(
                        Repositorio.subirImagen(this, id, "foto.jpg", base64),
                        new Repositorio.Resultado<Void>() {
                            @Override
                            public void exito(Void datos) {
                                alFinalizar.run();
                            }

                            @Override
                            public void error(String mensaje, boolean reintentar) {
                                fallo(mensaje);
                            }
                        }));
            } catch (IOException error) {
                principal.post(() -> fallo(error.getMessage()));
            }
        });
    }

    private void subirVideo(int id, Runnable alFinalizar) {
        if (archivoVideo == null) {
            alFinalizar.run();
            return;
        }
        File video = archivoVideo;
        tareas.execute(() -> {
            try {
                byte[] bytes = MultimediaUtil.leerBytes(this, Uri.fromFile(video));
                RequestBody cuerpo = RequestBody.create(bytes, MediaType.parse("video/mp4"));
                MultipartBody.Part parte = MultipartBody.Part.createFormData(
                        "archivo", MultimediaUtil.nombreArchivo(this, Uri.fromFile(video)), cuerpo);
                principal.post(() -> Repositorio.ejecutar(
                        Repositorio.subirVideo(this, id, parte),
                        new Repositorio.Resultado<Void>() {
                            @Override
                            public void exito(Void datos) {
                                alFinalizar.run();
                            }

                            @Override
                            public void error(String mensaje, boolean reintentar) {
                                fallo(mensaje);
                            }
                        }));
            } catch (IOException error) {
                principal.post(() -> fallo(error.getMessage()));
            }
        });
    }

    private void terminarBien() {
        formCargando.setVisibility(View.GONE);
        Toast.makeText(this, R.string.guardado, Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK);
        finish();
    }

    private void fallo(String mensaje) {
        formCargando.setVisibility(View.GONE);
        findViewById(R.id.botonGuardar).setEnabled(true);
        Toast.makeText(this, mensaje, Toast.LENGTH_LONG).show();
    }
}
