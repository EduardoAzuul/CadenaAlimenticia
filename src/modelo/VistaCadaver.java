package modelo;

// Un cadáver que espera a los descomponedores: se dibuja donde vivía el individuo,
// con un color según de qué murió.
public record VistaCadaver(int id, Especie especie, CausaMuerte causa) {}
