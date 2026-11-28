package modelo;

// Una fila de la tabla de agentes del panel: cómo terminó el día un individuo.
//   actividad  solo animales (null en plantas y descomponedores)
//   biomasa    solo plantas (-1 en los demás)
//   hilo       estado del Thread del agente a mitad del día (RUNNABLE, WAITING, BLOCKED, ...)
//   causa      si hoy salió de la región (estado != VIVO): de qué murió; null si sigue vivo o migró
public record FilaAgente(int id, Especie especie, EstadoAgente estado, Actividad actividad,
                         int energia, int edad, int biomasa, String hilo, CausaMuerte causa) {}
