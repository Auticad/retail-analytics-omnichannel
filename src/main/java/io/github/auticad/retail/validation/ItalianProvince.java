package io.github.auticad.retail.validation;

import static java.lang.annotation.ElementType.ANNOTATION_TYPE;
import static java.lang.annotation.ElementType.CONSTRUCTOR;
import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.ElementType.TYPE_USE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * Patch 7.1: la sigla deve essere una provincia italiana esistente (elenco in geo/province-it.csv).
 * Un valore null è considerato valido: l'obbligo lo esprime @NotBlank, come per i vincoli standard.
 */
@Documented
@Constraint(validatedBy = ItalianProvinceValidator.class)
@Target({METHOD, FIELD, ANNOTATION_TYPE, CONSTRUCTOR, PARAMETER, TYPE_USE})
@Retention(RUNTIME)
public @interface ItalianProvince {

    String message() default "Sigla di provincia non valida";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
