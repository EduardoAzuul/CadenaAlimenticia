# Conectar la simulación entre computadoras (Windows y Linux)

La simulación usa **TCP en el puerto 5000** (o el que pongas en el panel de inicio).
No hace falta apagar el firewall: basta con **permitir ese puerto** mientras se usa y
**quitar la regla** al terminar.

- **Computadora A** = la que elige *"Crear simulación"* (coordinador).
- **Computadora B** = la que elige *"Unirse a la simulación de otra computadora"*.

> Abre el puerto en **las dos**: si A se cae o se cierra, B toma el control de la
> simulación y abre ese mismo puerto.

---

## 1. Antes de empezar

1. Las dos computadoras deben estar en la **misma red** (misma Wi‑Fi o el hotspot de un celular).
2. Las dos necesitan **Java 21 o más nuevo** y la carpeta `Assets` junto a `src`.
3. Averigua la **IP de la computadora A**:

   | Sistema | Comando | Qué buscar |
   |---|---|---|
   | Windows | `ipconfig` (en `cmd`) | "Dirección IPv4" del adaptador Wi‑Fi |
   | Linux | `ip -4 -br addr` | la IP de `wlan…`/`wlp…` (sin el `/24`) |

   El panel de inicio también la muestra en la sección *"Conexión entre computadoras"*.
   Las dos IP deben empezar igual (por ejemplo `10.74.194.…` o `192.168.1.…`).

---

## 2. Abrir el puerto (activar)

### Linux (ufw, p. ej. Omarchy / Arch / Ubuntu)

```bash
sudo ufw allow 5000/tcp
sudo ufw status            # debe aparecer: 5000/tcp  ALLOW IN
```

Si tu distribución usa **firewalld** (Fedora, etc.) en lugar de ufw:

```bash
sudo firewall-cmd --add-port=5000/tcp      # solo hasta reiniciar
```

### Windows (PowerShell **como administrador**)

```powershell
New-NetFirewallRule -DisplayName "Cadena Alimenticia" -Direction Inbound -Protocol TCP -LocalPort 5000 -Action Allow -Profile Any
```

Además:

- Si al iniciar el programa Windows pregunta si permites el acceso a Java, acepta y marca
  **redes privadas y públicas**.
- Si aun así no conecta, cambia la red a **Privada**:
  *Configuración → Red e Internet → Wi‑Fi → (tu red) → Tipo de perfil de red → Privada*.

---

## 3. Probar que se ven

Con la simulación **ya creada en A**, prueba desde B (cambia la IP por la real de A):

**Desde Linux:**
```bash
timeout 3 bash -c '</dev/tcp/10.74.194.236/5000' && echo "Puerto abierto" || echo "No conecta"
```

**Desde Windows (PowerShell):**
```powershell
Test-NetConnection 10.74.194.236 -Port 5000      # debe decir TcpTestSucceeded : True
```

> No uses `ping` para probar: Windows lo bloquea por defecto aunque el puerto sí esté abierto.

---

## 4. Iniciar la simulación

1. **En A:** *"Crear simulación"*, puerto 5000, y en *"Regiones de otras computadoras"* pon
   cuántas regiones va a aportar B. Configura las tasas y regiones y presiona **Iniciar**.
2. **En B:** *"Unirse a la simulación de otra computadora"*, escribe la **IP de A**
   (borra el `192.168.` que viene por defecto si tu red es otra), mismo puerto, define
   **sus propias regiones** y presiona **Iniciar**.
3. La simulación empieza cuando se conectan todas las regiones. B usa los días, la pausa y
   las tasas de reproducción de A.
4. Los animales que migran a una región de la otra computadora se van en **lancha**; entre
   regiones de la misma computadora, en **combi**.
5. Para terminar antes, usa **"Terminar simulación"** en cualquier ventana de región
   (cae el meteorito en todas).

---

## 5. Si no conecta

| Síntoma | Causa probable | Qué hacer |
|---|---|---|
| "No conecta" de inmediato (*connection refused*) | Llegas a A, pero no hay simulación escuchando | Crea la simulación en A primero; revisa que el puerto sea el mismo |
| Tarda ~3 s y "No conecta" | Firewall de A, o la IP no es la correcta | Revisa la IP con `ipconfig`/`ip addr` y la regla del firewall en A |
| Todo bien configurado y sigue sin conectar | La red (escuela/oficina) aísla a los dispositivos entre sí | Conecten las dos computadoras al **hotspot de un celular** |
| "El puerto 5000 ya está en uso" | Otra simulación sigue abierta | Ciérrala o elige otro puerto (el mismo en A y B) |
| B dice que el nombre de región ya existe | A y B usan el mismo nombre de región | Cambia el nombre de las regiones en B |

---

## 6. Cerrar el puerto al terminar (desactivar)

### Linux (ufw)

```bash
sudo ufw delete allow 5000/tcp
sudo ufw status            # ya no debe aparecer 5000/tcp
```

Con firewalld:
```bash
sudo firewall-cmd --remove-port=5000/tcp
```

### Windows (PowerShell como administrador)

```powershell
Remove-NetFirewallRule -DisplayName "Cadena Alimenticia"
```

Si le diste "Permitir acceso" a Java cuando Windows preguntó, quita también esa autorización:
*Firewall de Windows Defender → Permitir una aplicación a través del firewall →*
busca **"OpenJDK Platform binary"** o **"Java(TM) Platform SE binary"** → desmárcala o elimínala.

Si cambiaste la red a **Privada**, regrésala a **Pública** (recomendado en redes de escuela o cafeterías):
*Configuración → Red e Internet → Wi‑Fi → (tu red) → Tipo de perfil de red → Pública*.

> El firewall nunca se apagó: solo se agregó y luego se quitó la excepción del puerto 5000.
