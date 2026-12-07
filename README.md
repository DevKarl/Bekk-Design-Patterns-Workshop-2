# Matkassen: når kravene vokser

Matkassen er en liten nettbutikk for dagligvarer, skrevet i Kotlin. Koden er ryddig og bruker fem av mønstrene fra presentasjonen: **Singleton, Builder, Facade, Strategy og Observer**.

Nå kommer det nye krav. Oppgaven er å **lese koden og finne ut hvilke mønstre som trengs, hvilket som må bort, og hvorfor**. Dere trenger ikke å kjøre appen. Skisser løsningen på papir, i pseudokode, eller prøv å implementere den hvis dere vil. Bruk gjerne AI til det men lest først om ulike patterns på nett som vi har gått gjennom (og andre nye!)
og tenk over mulige løsninger selv først.

Det finnes ikke én fasit. Flere løsninger kan være gode, og det er dem vi skal diskutere etterpå.

---

## Kodebasen

```
backend/src/main/kotlin/no/bekk/matkassen/
├── app/
│   ├── CheckoutService.kt  Styrer et kjøp fra start til slutt      FACADE
│   └── AppConfig.kt        Lager alle objektene og kobler dem sammen
├── payment/Payment.kt      Betaling via Stripe                    SINGLETON
├── pricing/Pricing.kt      Kunderabatt, kuponger og frakt         STRATEGY
├── events/Events.kt        E-post, SMS og Slack etter et kjøp     OBSERVER
├── domain/Domain.kt        Kunde, produkt og ordre                BUILDER
├── vendor/VendorSdks.kt    SDK-ene til Stripe, Vipps og Klarna (skal ikke endres)
├── web/                    HTTP og controller
├── db/                     SQL
└── Db.kt                   Databasetilkoblingen                   SINGLETON
```

## Et kjøp gjennom koden

Start i `app/CheckoutService.kt`. Fasaden gjør dette, i denne rekkefølgen:

1. Henter kunden og varene.
2. Regner ut prisen med strategiene i `pricing/Pricing.kt`.
3. Belaster kunden via `StripeBetaling` i `payment/Payment.kt`. Det er et `object` (Singleton), og kassen kaller det direkte.
4. Bygger ordren med `Order.Builder` og lagrer den.
5. Publiserer en hendelse. Lytterne i `events/Events.kt` sender e-post, SMS og Slack-varsel.

---

## Oppgaven (40 minutter)

### Krav 1: Vipps og Klarna

Kunden skal kunne betale med Stripe (kort, allerede ekisterende), Vipps eller Klarna-faktura, og kassen skal være testbar. Det skal også være enkelt å legge til en ny leverandør senere.

SDK-ene ligger i `vendor/VendorSdks.kt`. Legg merke til hvor ulike de er: Stripe vil ha cents, Vipps vil ha øre og svarer med et `Map`, og Klarna vil ha kroner og kaster exceptions.

1. `CheckoutService` kaller `StripeBetaling` direkte. Hva blir problemet nå som det kommer flere leverandører? Og hvordan tester man kassen uten å kalle Stripe?
2. Hvordan kan kassen snakke med tre leverandører med helt ulike API-er, uten å kjenne noen av dem?
3. Hvem bestemmer hvilken leverandør som brukes, og hvor bør det skje?
4. Hvilket av dagens mønstre passer ikke lenger?

### Krav 2: Ustabile leverandører

Etter lanseringen viser det seg at Stripe og Vipps av og til ikke svarer når kunden betaler. Kallet til leverandøren henger til det får timeout, og kunden får en feilmelding.

Dette skal på plass:

- **Prøv på nytt ved timeout.** Svarer ikke Stripe eller Vipps, prøver vi betalingen på nytt med en gang, inntil tre ganger. Ofte kan det bare være tilfeldige nettverksfeil (f.eks. tregt nett) og neste forsøk går gjennom.
- **...men ikke for Klarna.** Selv om vi ikke fikk svar, kan Klarna ha laget fakturaen. Prøver vi på nytt, kan kunden få to fakturaer. Klarna skal derfor aldri prøves på nytt.
- **Logg alle betalingskall.** For hver betaling logger vi leverandør, beløp, hvor lang tid det tok og hvordan det gikk.
- **Steng Vipps når Vipps er nede.** Har fem kjøp med Vipps feilet på rad, slutter vi å kalle Vipps i ett minutt. Kunden får beskjed med en gang om å velge en annen betalingsmåte, i stedet for å vente på nye timeouts.

**Begrensning:** Dere skal ikke endre koden som snakker med hver leverandør(Adapter), og ikke kassen (`CheckoutService`). Det nye skal legges til ved siden av.

1. Hvor bør «prøv på nytt», logging og «steng leverandøren» bo, når det skal gjelde noen leverandører, men ikke alle?
   *Hint: Kan du pakke noe inn i et objekt som har samme interface?*
2. Spiller det noen rolle i hvilken rekkefølge dette legges på?
   *Hint: Hva viser loggen hvis den ligger innenfor eller utenfor «prøv på nytt»?*
3. For å stenge Vipps må appen huske feil fra tidligere forsøk på kjøp (mislykkede retires). Hva betyr det for hvordan objektene lages?
   *Hint: Dette involverer muligens patterns vi ikke har gått igjennom. Spørr gjerne AI eller søk på nett*

---

## Til diskusjonen etterpå

Etter de 40 minuttene har vi 20 minutter i plenum: først diskusjon, så et tredje krav som vi løser sammen. Tenk gjennom dette i gruppa:

1. Hva i den opprinnelige koden gjorde det vanskelig å få inn de nye kravene?
2. Var den gamle koden feil, eller var den riktig for kravene den ble skrevet for?
3. Hvordan løste dere krav 2 uten å endre leverandørkoden eller kassen?
