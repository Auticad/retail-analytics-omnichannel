# Supervisione con l'AI

L'AI qui fa il revisore, non l'autore. Vale per tutti i moduli.

## Regole

1. Prima la verifica automatica, poi la revisione.
2. Non incollare password, chiavi o file `.env`.
3. Ogni osservazione dell'AI va controllata: chiedi un esempio eseguibile e provalo. Un modello linguistico può sbagliare con un tono sicuro.

## Prompt 1 · Revisione di una scelta

```text
Sei il revisore di uno sviluppatore junior. Ti incollo la consegna e il mio codice.
Non riscrivere il codice e non darmi la soluzione.
Indica al massimo tre problemi, in ordine di gravità. Per ciascuno:
- che cosa può andare storto, con un esempio di dati che lo dimostra;
- una domanda che mi aiuti a trovare la correzione.
Se una scelta è accettabile ma discutibile, dillo e nomina l'alternativa.
```

## Prompt 2 · Interrogazione

```text
Fammi cinque domande, una alla volta, sulle scelte tecniche di questo codice.
Aspetta la mia risposta. Se è sbagliata o vaga, dillo con chiarezza e spiega perché.
Non accettare "si fa così": chiedimi che cosa succederebbe facendo diversamente.
```

## Prompt 3 · Errore che non capisco

```text
Ti incollo il messaggio di errore e il punto del codice. Aiutami per gradi:
1. spiegami che cosa significa il messaggio;
2. solo se te lo chiedo, dimmi dove guardare;
3. solo se te lo chiedo ancora, proponi la correzione.
```

## Criteri di accettazione di un modulo

- [ ] La verifica automatica supera tutti i controlli.
- [ ] Hai risposto per iscritto alle domande "Perché" del modulo.
- [ ] La revisione con il prompt 1 non lascia problemi aperti, oppure hai scritto perché non li accetti.
- [ ] Ripartendo da zero, il risultato si ricrea con un solo comando.
