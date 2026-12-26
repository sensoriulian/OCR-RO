# OCR RO

Aplicație Android care citește textul din poze, documente scanate și PDF-uri. Citirea se face în telefon; aplicația nu are permisiunea de internet.

**[Descarcă ultima versiune](https://github.com/sensoriulian/OCR-RO/releases/latest)** (`OCR-RO.apk`, Android 9 sau mai nou)

## Ce face

- Scanează cu camera: găsește marginile, îndreaptă foaia, mai multe pagini odată
- Deschide poze din galerie și PDF-uri, sau le primește din alte aplicații prin „Distribuie”
- Scoate umbrele din poze
- Recunoaște textul românesc cu diacritice și marchează cuvintele nesigure; cifrele sunt verificate cu două motoare OCR
- Arată poza lângă text, ca să corectezi
- Salvează sau trimite ca PDF cu text căutabil, Word sau TXT
- Păstrează documentele într-o arhivă cu căutare (merge și fără diacritice)

## De știut

- Scanerul cu detectarea marginilor vine din Google Play Services. La prima folosire se descarcă, deci atunci e nevoie de internet pe telefon. Fără el se deschide camera obișnuită.
- Scrisul de mână se citește slab.
- `app/semnare.p12` este public, ca versiunile noi să se instaleze peste cele vechi. Instalează APK-ul doar de pe pagina de Releases a acestui repo.

## Compilare

GitHub Actions face APK-ul la fiecare modificare din `main`. Pe calculator, pune întâi [ron.traineddata](https://github.com/tesseract-ocr/tessdata_best/raw/4.1.0/ron.traineddata) în `app/src/main/assets/tessdata/`, apoi rulează `gradle assembleRelease`.

## Componente

Tesseract și modelul `ron` (Apache 2.0), Tesseract4Android (Apache 2.0), Google ML Kit, Jetpack Compose (Apache 2.0). `pdf.ttf` vine din Tesseract.
