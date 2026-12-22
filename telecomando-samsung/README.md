# Telecomando TV

App Android che comanda una smart TV Samsung attraverso la rete locale. Telefono e TV devono essere collegati allo stesso router, e la TV può esserlo sia in Wi-Fi sia con il cavo.

L'app usa il canale di controllo delle TV Samsung prodotte dal 2016 (porte 8001 e 8002), che non è documentato ufficialmente. Il formato dei messaggi è confrontato nei test con quello della libreria `samsungtvws` 3.0.7. Le TV precedenti usano protocolli diversi e non sono supportate.

Finora l'app è stata provata soltanto con una TV simulata, mai con una vera. In particolare resta da verificare il codice del tasto blu, perché le fonti riportano sia `KEY_BLUE`, usato qui, sia `KEY_CYAN`.

## Compilazione

Servono JDK 17 o successivo e l'SDK Android 36.

    ./gradlew :app:testDebugUnitTest
    ./gradlew :app:assembleRelease -PkeystoreFile=/percorso/chiave.jks -PkeystorePassword=...

La chiave di firma non è nel repository. Senza i due parametri l'APK viene firmato con la chiave di debug del computer che compila.
