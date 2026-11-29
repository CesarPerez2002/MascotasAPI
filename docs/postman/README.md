# Usar MascotasAPI desde Postman

La API se puede probar igual desde Scalar o desde Postman. La URL base es:

```
http://localhost:5176
```

## Importar en Postman

1. En Postman: **Import** → sube estos dos archivos:
   - `MascotasAPI.postman_collection.json`
   - `MascotasAPI.postman_environment.json`
2. Arriba a la derecha elige el ambiente **MascotasAPI - Local**.
3. Con la API ejecutándose, abre la colección **MascotasAPI** y corre las peticiones.

## Variables

| Variable | Valor | Uso |
|---|---|---|
| `baseUrl` | `http://localhost:5176` | No cambiar si corres localmente |
| `mascotaId` | `2` | Id de la mascota sobre la que trabajan imagen/video |
| `especieId` | `1` | Perro (catálogo semilla) |
| `nombreExistente` | `Max` | Nombre ya registrado, usado por la petición de 409 |

La petición **Crear mascota** guarda automáticamente el `id` devuelto en `mascotaId` (pestaña Scripts → Tests).

## 409 Conflict

La petición **Casos de error → 409 - Nombre duplicado** intenta crear una mascota llamada `{{nombreExistente}}`. Como el nombre ya existe, el servicio lanza `InvalidOperationException` y el middleware devuelve:

```json
{
  "status": 409,
  "title": "Conflicto",
  "detail": "Ya existe una mascota con el nombre 'Max'.",
  "instance": "/api/Mascotas"
}
```

La validación es insensible a mayúsculas y espacios, y también aplica al actualizar (excluyendo el propio registro).

## Subir un video

1. Abre **Video MP4 → Subir video MP4**.
2. Método `PUT`, URL `{{baseUrl}}/api/Mascotas/{{mascotaId}}/video`.
3. En **Body → form-data**, en la fila `archivo` cambia el tipo a **File** y selecciona tu `.mp4`.
4. No pongas `Content-Type` a mano: Postman genera `multipart/form-data` con su boundary.
5. **Send** → `204 No Content`.
6. Luego ejecuta **Ver video** → `200 OK` con `Content-Type: video/mp4`.

Límites: solo `.mp4` y máximo **30 MB**. Si el campo no se llama `archivo`, la API responde `400`.

## Códigos de respuesta

| Código | Cuándo |
|---|---|
| 200 | GET correcto |
| 201 | POST correcto (con cabecera `Location`) |
| 204 | PUT/DELETE correctos (cuerpo vacío) |
| 206 | GET de video con header `Range` |
| 400 | Datos inválidos (paginación, Base64, archivo ausente) |
| 404 | Mascota o archivo inexistente |
| 409 | `InvalidOperationException` del servicio (conflicto de negocio) |
| 413 | Imagen > 5 MB o video > 30 MB |
| 415 | Formato de imagen no soportado (debe ser JPG, PNG o WebP) |
