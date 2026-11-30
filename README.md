# Simulador distribuido de cadena alimenticia


Proyecto final de **Fundamentos de Programación en Paralelo**. Es un ecosistema en Java
donde **cada individuo corre en su propio hilo**, cada **región** es un nodo que se comunica
por **TCP**, y la simulación se puede repartir entre **varias computadoras** (Windows y Linux).

Hay cuatro especies que forman un ciclo cerrado:

```
 nutrientes del suelo ──► plantas ──► herbívoros (vacas) ──► depredadores (lobos)
        ▲                                    │                        │
        └──────── descomponedores ◄──── cadáveres ◄───────────────────┘
```

- **Plantas**: hacen fotosíntesis, absorben nutrientes, crecen (biomasa) y sueltan semillas.
- **Herbívoros**: se comen plantas enteras, se reproducen en pareja dentro de un nido y migran si no hay comida.
- **Depredadores**: cazan herbívoros (la presa puede escapar), digieren unos días, se reproducen en nido y también migran.
- **Descomponedores**: consumen cadáveres y devuelven nutrientes al suelo.

Los animales mueren de hambre, de vejez o cazados; las plantas, comidas o secas por falta de
nutrientes. Todo queda en una bitácora y en las gráficas del final.

---

## Características

- **Panel de inicio** para configurar días, pausa, puerto, tasas de reproducción por especie y
  cualquier número de regiones (población inicial, capacidad de carga, nidos, nutrientes y máximo de cadáveres).
- **Una ventana por región** con el ecosistema animado: la vaca camina a la planta, el lobo
  corre a la vaca, las parejas van al nido y nace la cría, los cadáveres se desvanecen con los días.
- **Migración** entre regiones: en **combi** si la región está en la misma computadora y en
  **lancha** si está en otra.
- **Tabla de agentes en vivo** (energía, edad, actividad, estado del hilo, causa de muerte) enlazada
  con los monitos: al dar clic en uno se selecciona su fila y viceversa.
- **Tabla de búferes y secciones críticas** en vivo: cuántos elementos hay, qué agentes están dentro
  y quién esperaba el semáforo o el candado a mitad del día.
- **Ventana de totales** de todo el sistema por región.
- **Botón "Terminar simulación"**: cae un meteorito en todas las regiones y se abren los resultados.
- **Ventana de resultados**: resumen, gráficas de población por día y de muertes por causa, y tabla por día.
- **Tolerancia a fallos**: si una región se cae, la simulación sigue con las demás; si se cae la
  computadora coordinadora, otra toma el control y continúa desde el último día.

---

## Conceptos de programación paralela

| Concepto | Dónde se usa | Clase |
|---|---|---|
| Un hilo por agente | Cada planta, vaca, lobo y descomponedor es un `Runnable` | `agentes.Agente` |
| Barrera de días | `Phaser`: todos los agentes terminan el día antes de empezar el siguiente | `region.Region` |
| Barrera distribuida | El coordinador manda `TICK` y espera el `TICK_DONE` de todas las regiones (con timeout) | `soporte.Reloj` |
| Productor-consumidor (búfer > 1) | Plantas disponibles, presas, materia muerta y nutrientes con dos semáforos justos (`fair`) + lock | `region.recursos.BuferRecurso` |
| Capacidad de carga | Un `Semaphore` por especie: hay que reservar lugar antes de nacer o llegar migrando | `region.Region` |
| Sección crítica (búfer = 1) | Estado de la presa (`tryLock` + `compareAndSet VIVO→CAZADO`), biomasa de la planta, bitácora | `Animal`, `Planta`, `Bitacora` |
| Variables atómicas | Contadores de población y de muertes por causa | `region.recursos.ContadoresPoblacion` |
| Variables de condición | Nido para dos: el primero espera (`awaitNanos` con timeout) y el segundo lo despierta | `region.recursos.Nido` |
| Evitar interbloqueo | Orden fijo de candados (especie → nido) y esperas con timeout en todos los recursos | `Region.buscarLugarEnNido` |
| Evitar inanición | Semáforos justos y probabilidad de éxito de caza que baja con pocas presas | `BuferRecurso`, `Depredador` |
| Paso de mensajes | JSON por línea sobre TCP, sin memoria compartida entre nodos | `distribuido.ConexionTCP`, `Json`, `Mensaje` |
| Migración en dos fases | `REQUEST → ACK/NACK → TRANSFER → ARRIVED` para que ningún animal se duplique ni se pierda | `distribuido.ProtocoloMigracion` |
| Detección de fallos | Heartbeats cada segundo; una región sin latido en 5 s se marca caída | `distribuido.nodos.NodoCoordinador` |
| Elección de sucesor | El coordinador reparte la lista de computadoras candidatas; la primera viva levanta un coordinador nuevo | `distribuido.Respaldo` |

---

## Arquitectura distribuida

Topología en **estrella**: todos los nodos se conectan al coordinador y él reenvía los mensajes
entre regiones.

```
                        ┌──────────────────────────┐
                        │     NodoCoordinador      │
                        │  Reloj (días) + Monitor  │
                        └────────────┬─────────────┘
             TICK / STATS / REGIONES │ TCP (puerto 5000)
        ┌──────────────┬─────────────┼──────────────┬──────────────┐
  NodoRegion      NodoRegion     NodoRegion      NodoPanel      NodoPanel
  "Pradera"        "Bosque"     (otra compu)   (ventanas A)   (ventanas B)
```

- **NodoCoordinador**: aloja al `Reloj` (manda los días) y al `Monitor` (junta estadísticas,
  detecta extinciones y las reenvía a los paneles). Vigila los heartbeats.
- **NodoRegion**: tiene sus agentes y búferes; solo avanza cuando le llega un `TICK`. Cada día:
  aplica las migraciones que llegaron → meteorización del suelo → banco de semillas →
  los agentes hacen su día → manda `STATS` → manda `TICK_DONE`.
- **NodoPanel**: solo observa; abre una ventana por región con los `STATS` que recibe.

Todas las regiones son vecinas de todas. Los tipos de mensaje están en
[`TipoMensaje.java`](src/distribuido/TipoMensaje.java).

---

## Requisitos

- **JDK 25 o más nuevo** para el punto de entrada `Main.java` (usa `void main()` sin clase).
  El resto del código compila con **Java 21**; con 21–24 se puede arrancar directo `visual.PanelInicio`.
- La carpeta **`Assets`** junto a `src` (las imágenes de las especies). Si no se encuentra, el panel
  dibuja bolitas de colores.
- Sin librerías externas: solo la biblioteca estándar de Java (Swing, `java.util.concurrent`, sockets).

---

## Cómo ejecutar

### Desde IntelliJ IDEA

Abre la carpeta del proyecto (ya trae el módulo `Proyecto_CadenaAlimenticia.iml`) y ejecuta
`src/Main.java`.

### Desde la terminal

Desde la carpeta raíz del proyecto:

**Windows (PowerShell)**
```powershell
javac -encoding UTF-8 -d out (Get-ChildItem -Recurse src -Filter *.java).FullName
```
```powershell
java -cp out Main
```

**Linux / macOS**
```bash
javac -encoding UTF-8 -d out $(find src -name "*.java")
java -cp out Main
```

Se abre el **panel de inicio**. Con los valores por defecto (regiones *Pradera* y *Bosque*,
150 días, 300 ms de pausa) basta con presionar **Iniciar simulación**.

### Con dos o más computadoras

1. En la computadora **A** elige *"Crear simulación"* e indica cuántas regiones aportarán las demás.
2. En la computadora **B** elige *"Unirse a la simulación de otra computadora"*, escribe la IP de A
   y define sus propias regiones (con nombres distintos).
3. La simulación arranca cuando se conectan todas las regiones.

Hay que abrir el puerto en el firewall de las dos computadoras. La guía paso a paso para
Windows y Linux (abrir el puerto, probar la conexión, resolver problemas y cerrarlo al terminar)
está en **[CONEXION_ENTRE_COMPUTADORAS.md](CONEXION_ENTRE_COMPUTADORAS.md)**.

### Otros puntos de entrada

| Clase | Qué hace |
|---|---|
| `distribuido.LanzadorLocal` | Arranca coordinador, panel y dos regiones en esta computadora sin pasar por el panel de inicio |
| `distribuido.nodos.NodoCoordinador [puerto] [días] [pausaMs] [mínRegiones] [%P] [%H] [%Dp] [%Ds]` | Solo el coordinador |
| `distribuido.nodos.NodoRegion <nombre> [host] [puerto] [plantas] [herb] [depred] [descomp] ...` | Una región que se conecta a un coordinador |
| `distribuido.nodos.NodoPanel [host] [puerto]` | Solo las ventanas de visualización |
| `visual.DemoRegion [plantas] [días] [pausaMs] [depredadores] [--cerrar]` | Una sola región sin red (prueba rápida) |
| `visual.DemoVisual` | Prueba de las ventanas con números fijos |

Ejemplo, todo por separado en la misma computadora:

```bash
java -cp out distribuido.nodos.NodoCoordinador 5000 100 300 2
java -cp out distribuido.nodos.NodoRegion Pradera localhost 5000
java -cp out distribuido.nodos.NodoRegion Bosque localhost 5000
java -cp out distribuido.nodos.NodoPanel localhost 5000
```

---

## Parámetros principales

Configurables desde el panel de inicio:

| Parámetro | Por defecto | Descripción |
|---|---|---|
| Días a simular | 150 | Ciclos que manda el Reloj |
| Pausa entre días | 300 ms | Solo para poder ver la animación (0 = lo más rápido posible) |
| Puerto | 5000 | Puerto TCP del coordinador |
| Reproducción (%) | P 40 · H 40 · Dp 100 · Ds 100 | Probabilidad diaria de intentar reproducirse cuando ya puede |
| Región *Pradera* | 20 P, 10 H, 3 Dp, 5 Ds | Capacidades 80/60/15/30, 6 nidos de herbívoros, 3 de depredadores, 150 nutrientes, 40 cadáveres |
| Región *Bosque* | 5 P, 10 H, 2 Dp, 5 Ds | Región pobre: caben solo 15 plantas, así que sus herbívoros tienden a migrar |

Los valores biológicos de cada especie (energía inicial, costo diario, edad máxima, umbral de
reproducción, probabilidad de migrar, etc.) son constantes al inicio de cada clase en
[`src/agentes`](src/agentes).

---

## Estructura del proyecto

```
CadenaAlimenticia/
├── Assets/                    Imágenes de cada especie y actividad (nace, come, descansa, duerme,
│                              se reproduce), combi, lancha y meteorito
├── docs/
│   ├── diagramas/             Diagrama BPMN del sistema (draw.io)
│   └── pasados/               Entregas y avances anteriores (PDF y draw.io)
├── src/
│   ├── Main.java              Punto de entrada: abre el panel de inicio
│   ├── agentes/               Agente, Animal, Planta, Herbivoro, Depredador, Descomponedor
│   ├── region/                Region (barrera, capacidad de carga, nidos) y PuertaMigracion
│   │   └── recursos/          BuferRecurso, Nido, ContadoresPoblacion, Bitacora
│   ├── soporte/               Reloj (días y barrera distribuida) y Monitor (estadísticas)
│   ├── distribuido/           TCP, JSON, mensajes, protocolo de migración, respaldo del coordinador
│   │   └── nodos/             NodoCoordinador, NodoRegion, NodoPanel, ConfigRegion
│   ├── modelo/                Enums y records compartidos (Especie, Actividad, CausaMuerte, vistas)
│   └── visual/                Ventanas Swing: inicio, región, tablas, totales, gráficas y resultados
└── CONEXION_ENTRE_COMPUTADORAS.md
```

---

## Documentación

- [Diagrama BPMN del sistema](docs/diagramas/CadenaAlimenticia_BPMN.drawio) (se abre con [draw.io](https://app.diagrams.net/))
- [Relación entre agentes](docs/pasados/sirven/RelacionAgentes.pdf)
- [BPMN detallado de cada agente](docs/pasados/sirven/BPMNTodosDetallados.pdf)
- [Guía de conexión entre computadoras](CONEXION_ENTRE_COMPUTADORAS.md)
