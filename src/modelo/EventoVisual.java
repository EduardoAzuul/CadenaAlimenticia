package modelo;

// Algo que pasó entre dos individuos durante el día, para que el panel lo anime.
//   COMIO_PLANTA  herbívoro (actor) se comió una planta (objetivo); dato = energía ganada
//   CAZO          depredador (actor) cazó a un herbívoro (objetivo); dato = energía ganada
//   DESCOMPUSO    descomponedor (actor) se comió un cadáver (objetivo); dato = causa de muerte (ordinal)
//   NACIO         cría (actor) nació en un nido; dato = índice del nido (-1 si no tiene nido)
//   MIGRO         animal (actor) se fue a otra región; dato = 1 si esa región está en otra computadora
//   LLEGO         animal (actor) llegó de otra región; dato = 1 si venía de otra computadora
// Si no hay objetivo, objetivo = null y objetivoId = -1.
public record EventoVisual(Tipo tipo, Especie actor, int actorId, Especie objetivo, int objetivoId, int dato) {
    public enum Tipo { COMIO_PLANTA, CAZO, DESCOMPUSO, NACIO, MIGRO, LLEGO }
}
