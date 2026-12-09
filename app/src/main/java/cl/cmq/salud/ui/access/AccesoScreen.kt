package cl.cmq.salud.ui.access

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import cl.cmq.salud.model.Usuario
import cl.cmq.salud.model.Rol
import cl.cmq.salud.ui.components.*
import cl.cmq.salud.ui.theme.GrisTexto

@Composable
fun InicioSesionScreen(autenticando: Boolean, errorAcceso: String?, onEntrar: (String, String) -> Unit) {
    var correo by rememberSaveable { mutableStateOf("") }
    var contrasena by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Encabezado()
        Text("Bienvenido", style = MaterialTheme.typography.headlineLarge)
        ElevatedCard(colors = CardDefaults.elevatedCardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                IconoCircular(Icons.Outlined.PersonOutline, Modifier.size(78.dp))
                Text("Iniciar sesión", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(correo, { correo = it }, label = { Text("Correo Funcionario") },
                    modifier = Modifier.fillMaxWidth(), enabled = !autenticando, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                OutlinedTextField(contrasena, { contrasena = it }, label = { Text("Contraseña") },
                    modifier = Modifier.fillMaxWidth(), enabled = !autenticando, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                if (errorAcceso != null) {
                    Text(errorAcceso, color = MaterialTheme.colorScheme.error)
                }
                BotonPrincipal(if (autenticando) "Verificando…" else "Entrar", {
                    onEntrar(correo, contrasena)
                    contrasena = ""
                }, habilitado = !autenticando)
            }
        }
    }
}

@Composable
fun AccesoScreen(usuarios: List<Usuario>, seleccionado: Usuario?, onSeleccionar: (Long) -> Unit, onEntrar: () -> Unit,
    autenticando: Boolean, errorAcceso: String?, puedeConfigurarBiometria: Boolean, onConfigurarBiometria: () -> Unit,
    onMantenerUsuario: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Encabezado()
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Bienvenido", style = MaterialTheme.typography.headlineLarge)
            Text("Selecciona un perfil para continuar", color = GrisTexto, style = MaterialTheme.typography.bodyLarge)
        }
        ElevatedCard(colors = CardDefaults.elevatedCardColors(containerColor = Color.White),
            elevation = CardDefaults.elevatedCardElevation(3.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                IconoCircular(Icons.Outlined.PersonOutline, Modifier.size(78.dp))
                Text("Acceso de demostración", style = MaterialTheme.typography.titleLarge)
                SelectorOpciones("Usuario", seleccionado?.nombre ?: "Selecciona un usuario", usuarios, { it.nombre }, { onSeleccionar(it.id) },
                    habilitado = !autenticando,
                    onPulsacionProlongada = if (seleccionado?.rol == Rol.REVISOR && !autenticando) onMantenerUsuario else null)
                if (seleccionado != null) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Perfil: ${seleccionado.rol.etiqueta}", color = GrisTexto)
                        Text(seleccionado.centro, color = GrisTexto)
                    }
                }
                if (seleccionado?.rol == Rol.REVISOR) AvisoInformativo(
                    "Este perfil requiere verificar tu identidad con la biometría del dispositivo.", Icons.Outlined.Fingerprint)
                if (errorAcceso != null) Text(errorAcceso, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium)
                if (puedeConfigurarBiometria) TextButton(onClick = onConfigurarBiometria) { Text("Configurar biometría") }
                BotonPrincipal(if (autenticando) "Esperando verificación…" else if (seleccionado?.rol == Rol.REVISOR) "Verificar identidad y entrar" else "Entrar",
                    onEntrar, habilitado = seleccionado != null && !autenticando,
                    icono = if (seleccionado?.rol == Rol.REVISOR) Icons.Outlined.Fingerprint else null)
            }
        }
        Text("Utiliza un usuario ficticio para explorar la aplicación.", color = GrisTexto, style = MaterialTheme.typography.bodyMedium)
        PieDemostracion()
    }
}
