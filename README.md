# Svensk bolånekalkylator och hjälp i bostadssökandet

Det är svårt att hålla reda på alla lägenheter och villor när man är på jakt efter bostad 
och svårt att beräkna om man verkligen har råd med ett bostadslån och om kalkylen är realistisk.

Detta program hjälper till med detta, det är en skrivbordsapplikation (för Windows, Mac och Linux) för att spara och hålla reda på alla objekt,
att göra en bolånekalkyl, och stämma av detta på ett ekonomiskt sätt med hushållsekonomin.

Beräkna lånebelopp, belåningsgrad, ränta, amortering, skattereduktion och
månadskostnad. Under **Kvar att leva på (KALP)** kan du testa ränteläget
mot hushållets inkomster och utgifter.

KALP är inspirerad av information från
[Konsumenternas](https://www.konsumenternas.se/lan--betalningar/lan/sa-fungerar-ett-lan/kreditprovning-och-kreditupplysning/)
och [Konsumentverket](https://www.konsumentverket.se/ekonomi/budgetkalkylen-att-gora-en-budget/).

Appen fungerar också som en egen liten lokal databas för bostadssökandet.
Spara lägenheter och villor med adress, kommentar, annonslänk, bild,
bolåneuppgifter och beräknat resultat. På så sätt håller du reda på vilket
objekt som är vilket och vilka lägenheter eller villor du har tittat på.
Objekt kan öppnas från objektmenyn, ändringar autosparas och bilder stöder
JPEG och PNG upp till 8 MB och 20 megapixlar.

## Köra programmet

Java och [Leiningen](https://leiningen.org/) krävs.

```shell
lein run
```

Kör testerna med:

```shell
lein test
```

Sparade objekt lagras utanför Git-arkivet i användarens lokala
applikationsdata.

## Licens

Copyright (C) 2026 Johan Andersson.

Projektet distribueras under [GNU General Public License version 3](LICENSE.md).
