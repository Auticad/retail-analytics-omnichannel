package io.github.auticad.retail.dto;

/** Patch 7.1: una provincia dell'elenco chiuso (sigla, nome, regione). */
public record ProvinceResponse(String code, String name, String region) {
}
