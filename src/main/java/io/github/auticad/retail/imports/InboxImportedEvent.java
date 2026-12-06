package io.github.auticad.retail.imports;

/** Pubblicato quando l'import della cartella ha elaborato almeno un file (fase 13: avvia le previsioni). */
public record InboxImportedEvent(int files) {
}
