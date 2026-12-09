# CMQ Salud — Gestión documental

Aplicación Android para consultar y gestionar antecedentes laborales y administrativos de funcionarios de CMQ Salud. Proyecto académico DSY1105 de Ángel Quintero, Food Fontus y Máximo Lugo, sección 004-D, docente Bastian Lisperguer.

## Acceso y recorrido

En la pantalla inicial, completa **Correo Funcionario** y **Contraseña**. Supabase Auth verifica las credenciales. El perfil asociado a la cuenta determina el nombre, el centro y si la aplicación abre **Mis documentos** o **Documentos por revisar**.

| Perfil de prueba | Rol | Centro |
| --- | --- | --- |
| Ángel Quintero | Funcionario | Centro Médico Quilpué |
| Food Fontus | Funcionario | Centro Médico Quilpué |
| Máximo Lugo | Funcionario | Centro Médico Belloto |
| Dr. Pedro Soto | Revisor | Centro Médico Quilpué |

Los correos y las contraseñas de demostración se distribuyen por separado. En **Mis documentos** están la búsqueda, los filtros, el detalle y el calendario de feriados. El revisor dispone de bandejas de pendientes y de sus decisiones. **Actualizar documentos** vuelve a consultar Supabase desde el listado habitual.

Los cinco documentos base del prototipo se cargaron en Supabase con su titular, centro, estado e historial. La app genera sus PDF de muestra cuando se abren. Los registros y adjuntos creados anteriormente en instalaciones particulares permanecen en su almacenamiento local.

## Arquitectura y persistencia

~~~text
Compose → CmqViewModel → SupabaseDocumentoRepository → SupabaseApiService → Retrofit
                              ↓
              Supabase Auth y PostgREST / PostgreSQL
                              ↓
          JSON → DTO → Modelo Documento → UiState / StateFlow → Compose
~~~

- **Acceso:** `POST /auth/v1/token?grant_type=password` y `GET /rest/v1/cmq_perfiles`. El token permanece en memoria durante la sesión.
- **Documentos:** `GET /rest/v1/cmq_documentos`. La política RLS devuelve documentos propios al funcionario y documentos de su centro al revisor.
- **Estados:** el ViewModel expone carga, datos o mensaje de error. Una actualización fallida permite reintentar sin perder el listado ya obtenido.
- **Adjuntos:** se abren en el visor existente. El proyecto incluye el flujo para capturar con Android, importar PDF o imagen y mostrar la vista previa.
- **Room:** `RoomDocumentoRepository`, `DocumentoEntity`, `DocumentoDao` y `CmqRoomDatabase` conservan el código y las pruebas de persistencia local. El listado de esta versión se obtiene de Supabase.
- **Calendario:** el botón consulta los feriados de Chile mediante `GET https://date.nager.at/api/v3/PublicHolidays/{año}/CL`. El detalle de un documento pendiente usa la misma API para mostrar **Revisión estimada** con la fecha. El cálculo parte de la fecha de carga en la zona de Santiago y excluye sábados, domingos y feriados públicos nacionales o de Valparaíso. Si falla la consulta, el registro queda disponible y se ofrece reintentar el calendario.

### Escritura y adjuntos remotos

El proyecto de Supabase tiene aplicada la migración `20261208020000_escritura_adjuntos.sql`. La app permite registrar, editar, eliminar y revisar documentos de acuerdo con el rol, el titular y el centro, que se validan en el servidor. Los adjuntos nuevos se guardan junto con su documento en una transacción y se descargan con la sesión del usuario. En otro dispositivo, **Actualizar documentos** vuelve a consultar los cambios guardados. Para preparar una compilación de solo lectura se puede usar `-PcmqHabilitarEscrituraNube=false`.

El APK contiene solo la clave publicable del proyecto. La autorización de cada cuenta es responsabilidad de Supabase Auth y de las políticas de la base de datos.

## Ejecutar y comprobar

Abrir la raíz del repositorio en Android Studio, sincronizar Gradle y ejecutar el módulo **app** en un dispositivo Android con conexión a Internet. El proyecto utiliza Android SDK 37, requiere Android 8 (API 26) o superior y configura el daemon de Gradle con JDK 25.

~~~powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
~~~

En Linux y macOS se puede usar `bash ./gradlew` con las mismas tareas. El APK de depuración se genera en `app/build/outputs/apk/debug/app-debug.apk`. En Windows, si la ruta del proyecto contiene tildes, utilizar una caché de Gradle sin tildes para evitar problemas con el ejecutor de pruebas.

Para la defensa, comprobar el acceso con la cuenta de funcionario y con la del revisor, abrir un documento y su PDF de ejemplo, actualizar el listado y mostrar el error que aparece al perder la conexión.

## Incorporar el ZIP al repositorio

Trabaja en un clon del repositorio de GitHub, en la rama que use tu equipo. Extrae el ZIP aparte y copia **el contenido de `CMQ-Salud/`** a la raíz del clon. Incluye `.gitignore` y conserva el directorio `.git` del clon. Si ya tienes cambios locales en los mismos archivos, revisa las diferencias antes de reemplazarlos.

~~~bash
git status --short --branch
git add -- .gitignore README.md app build.gradle.kts gradle gradle.properties gradlew gradlew.bat settings.gradle.kts supabase/migrations
git diff --cached --stat
git commit -m "Integra Supabase y estima el día hábil de revisión"
git push -u origin HEAD
~~~
