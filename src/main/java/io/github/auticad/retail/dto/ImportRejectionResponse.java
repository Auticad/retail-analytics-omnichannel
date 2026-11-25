package io.github.auticad.retail.dto;

/**
 * Fase 8: una riga scartata durante l'import.
 *
 * @param lineNumber numero della riga nel file (1 = intestazione; 0 = il file nel suo insieme)
 * @param content    contenuto originale della riga, troncato a 500 caratteri
 */
public record ImportRejectionResponse(int lineNumber, String reason, String content) {
}
