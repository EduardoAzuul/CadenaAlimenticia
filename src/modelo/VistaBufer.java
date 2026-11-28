package modelo;

import java.util.List;

// Un búfer, semáforo o sección crítica de la región, para el panel.
//   tipo        "Búfer", "Semáforo" o "Sección crítica"
//   cantidad    cuántos hay dentro (al terminar el día); capacidad = 0 si no tiene tope
//   ids         qué agentes están dentro (vacío si son unidades, como los nutrientes)
//   esperando   qué agentes estaban esperando entrar o tenían el candado a mitad del día
//   nota        quién produce / consume, reservas, crías, etc.
public record VistaBufer(String nombre, String tipo, int cantidad, int capacidad,
                         List<Integer> ids, List<Integer> esperando, String nota) {}
