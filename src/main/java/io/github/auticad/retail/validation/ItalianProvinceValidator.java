package io.github.auticad.retail.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** Patch 7.1: controlla la sigla contro l'elenco chiuso di {@link ItalianProvinces}. */
public class ItalianProvinceValidator implements ConstraintValidator<ItalianProvince, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        return value == null || ItalianProvinces.isValid(value);
    }
}
