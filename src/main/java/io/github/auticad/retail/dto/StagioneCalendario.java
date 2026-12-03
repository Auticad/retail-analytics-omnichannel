package io.github.auticad.retail.dto;

import java.time.LocalDate;

/**
 * Fase 12-ter: dove si trova, alla data di valutazione, una stagione (PE o AI) nel suo calendario: stagione piena,
 * pre-saldi (promozioni vietate), saldi o outlet.
 *
 * @param annata                  per esempio AI26 (da luglio 2026 ai saldi di gennaio-febbraio 2027) o PE27
 * @param fase                    IN_STAGIONE, PRE_SALDI, SALDI o OUTLET
 * @param inizioPreSaldi          primo giorno di divieto delle promozioni
 * @param inizioSaldi             primo sabato di gennaio (AI) o di luglio (PE)
 * @param fineSaldi               fine di febbraio (AI) o 31 agosto (PE)
 * @param giorniAllaFineStagionePiena  giorni dalla data di valutazione al giorno prima dei saldi; nullo se già iniziati
 */
public record StagioneCalendario(String stagione, String annata, String fase, LocalDate inizioPreSaldi,
                                 LocalDate inizioSaldi, LocalDate fineSaldi, Long giorniAllaFineStagionePiena) {
}
