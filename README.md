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
Spara lägenheter och villor med adress, kommentar, annonslänk, bilder,
bolåneuppgifter och beräknat resultat. På så sätt håller du reda på vilket
objekt som är vilket och vilka lägenheter eller villor du har tittat på.
Objekt kan öppnas från objektmenyn och ändringar autosparas. Lägg till valfritt
antal bilder i JPEG eller PNG, högst 8 MB och 20 megapixlar per bild. Den
första bilden är omslag; i bildförhandsvisningen kan du bläddra mellan bilderna
och ta bort enskilda bilder. Tar du bort omslaget blir nästa bild omslag.
Tidigare sparade bilder behålls.

Via **File → Sök objekt** kan du söka i sparade text- och sifferuppgifter,
även bland arkiverade objekt. Flera sökord kan matcha olika fält. Klicka på en
träff för att öppna objektet. Markera **Endast kommande visningar** för att
begränsa sökningen till framtida visningsdatum, även för arkiverade objekt.
Själva bilddatan är inte sökbar.

Markera om du har varit på visning och ange vid behov visningsdatum och tid
med datum- och tidväljarna. I objektlistan visas en grön bock för besökta
objekt och datum och tid för kommande visningar. Arkivera objekt för att
dölja dem i listan; välj **Visa arkiverade** för att visa dem igen. Ta bort
arkivmarkeringen i objektet för att återställa det. I väljarna klickar du på
år, månad, dag, timme eller minut och ändrar värdet med pilarna.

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

## Utveckling

Huvudfönstret sätts ihop i [gui.clj](src/gui.clj). Gränssnittet för bilder,
visningar och KALP ligger i [ui_image.clj](src/ui_image.clj),
[ui_viewing.clj](src/ui_viewing.clj) respektive [ui_kalp.clj](src/ui_kalp.clj).
Dialogerna är uppdelade på [objekt](src/ui_object_dialogs.clj),
[bolånekalkyl](src/ui_mortgage_dialogs.clj) och [hjälp](src/ui_about.clj).
Gemensamma komponenter, meddelanden och stilar finns i
[ui_components.clj](src/ui_components.clj), [ui_feedback.clj](src/ui_feedback.clj)
och [ui_style.clj](src/ui_style.clj).

## Licens

Copyright (C) 2026 Johan Andersson.

Projektet distribueras under [GNU General Public License version 3](LICENSE.md).

Programikonen bygger på [Home-ikonen från Heroicons](https://github.com/tailwindlabs/heroicons/blob/master/optimized/24/solid/home.svg),
Copyright © Tailwind Labs, Inc., och har anpassats med färg och bakgrund.
Heroicons distribueras under [MIT-licensen](resources/icons/HEROICONS-LICENSE.txt).
