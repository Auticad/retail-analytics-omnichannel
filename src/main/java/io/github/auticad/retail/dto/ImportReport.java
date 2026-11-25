package io.github.auticad.retail.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Fase 8: esito dell'import di un file dei negozi.
 *
 * @param batchId            riga del registro import_batch; per ALREADY_IMPORTED è l'import originale
 * @param status             COMPLETED (nessuno scarto), PARTIAL (alcune righe scartate), REJECTED (file non
 *                           utilizzabile o tutte le righe scartate), ALREADY_IMPORTED (stesso contenuto già elaborato)
 * @param rowsRead           righe di dati lette, esclusa l'intestazione
 * @param rowsLoaded         righe nuove scritte nel database
 * @param rowsDuplicate      righe già presenti, quindi non riscritte: non sono errori
 * @param rowsUpdated        solo ingressi e funnel: valori già presenti e corretti dal file
 * @param rowsRejected       righe scartate, ognuna con il motivo in rejections
 * @param transactionsLoaded scontrini nuovi (solo file delle vendite)
 * @param rejections         primi scarti con motivo; l'elenco completo è in GET /api/v1/imports/{id}
 */
public record ImportReport(Long batchId, String fileName, String fileType, String storeCode, LocalDate businessDate,
                           String status, int rowsRead, int rowsLoaded, int rowsDuplicate, int rowsUpdated,
                           int rowsRejected, int transactionsLoaded, long durationMs, LocalDateTime importedAt,
                           String importedBy, String message, List<ImportRejectionResponse> rejections) {
}
