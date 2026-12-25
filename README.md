# PrintBridge
[![Download APK](https://img.shields.io/badge/Download-Android%20APK-2EA44F?style=for-the-badge&logo=android&logoColor=white)](https://github.com/Shobhit-S-Baghel/PrintBridge/releases/download/v0.1.0/PrintBridge.apk)

**Android 8+ · Local network printing · 0.1.0 preview · GPL-2.0-or-later**

Print a PDF or photo from Android to a network printer or a USB printer connected to a compatible print server. The phone renders the job. An OpenWrt router running p910nd can forward it to the USB printer while every computer is off.

<p>
  <img src="docs/start.png" width="245" alt="PrintBridge home with printer discovery and a test page">
  <img src="docs/laserjet.png" width="245" alt="HP LaserJet M1005 setup with RAW port 9100 and an empty address field">
</p>

## First page

1. Install the signed APK and connect to the same trusted LAN as the printer.
2. Choose **Find printers** for advertised devices. Choose **Enter address** for a printer or server with a known private IPv4 address. Check the destination and connection details before saving.
3. For a modern printer try **IPP** and **Automatic**. For a USB printer behind a RAW server, choose the language supported by the actual printer. For an M1005 behind p910nd, **HP M1005 on OpenWrt** fills in the language and port. Enter the server address once and tap **Save**.
4. Tap **Check connection**, then **Print test page** and confirm one copy. A reachable port proves only that the server answered. Look at the actual sheet before sending a document.
5. Choose a PDF or photo, or use Android's Share menu. Tap **Options** for a contiguous page range and copies. Tap the thumbnail to see the first selected page or return to the test sheet.

Use **Printers** to switch between saved destinations or add another. **Edit** changes or removes the active profile. Each device stores its own list. To use an app's native Print command, open **Android print settings** in PrintBridge and enable the PrintBridge service. Save a printer in PrintBridge first.

## Choosing a connection

| Connection | Typical port | Setup |
| --- | --- | --- |
| IPP | 631 | Use the advertised resource or enter the queue path, often `/ipp/print`. |
| IPPS | 631 | The server must present a certificate trusted by Android and valid for the selected IP address. |
| RAW / JetDirect | 9100 | Select the printer language manually. For OpenWrt, enable p910nd for the USB printer on the LAN. |
| LPR | 515 | Enter the server's queue name and select a compatible language. Servers requiring a privileged client port may refuse the job. |

Discovery uses Android DNS-SD for `_ipp`, `_ipps`, `_pdl-datastream` and `_printer`. A server can accept jobs without advertising a service. A USB port or a proprietary USB-sharing service alone does not provide a RAW queue.

## Output formats

Compatibility depends on both the server protocol and the printer language. These are implementation targets. No physical printer has been certified with this build.

| Format | What to check |
| --- | --- |
| PDF Direct | The device or queue must accept PDF. PrintBridge creates a new image-based PDF containing only selected pages. |
| PWG Raster | IPP or IPPS with an appropriate raster mode. Supports sGray 8-bit, sRGB 8-bit and black 1-bit. |
| Apple Raster (URF) | IPP or IPPS with W8 or SRGB24. |
| PostScript | Level 2 or later, including compatible emulation. Color and grayscale. |
| PCL 5 / 5e / 5c | Monochrome raster at 300 dpi. PCL XL alone is insufficient. |
| JPEG Direct | One sheet per job. Check photo tray and paper defaults. |
| HP XQX | LaserJet M1005 and compatible XQX devices. A4, 600 dpi, monochrome. |
| HP ZjStream | Experimental 1018 / 1020 / 1022 and Pro P1102 / P1566 variants. A4, 600 dpi, monochrome. |
| ESC/POS | Experimental GS v 0 raster for 384- or 576-dot printers. Scales the page to receipt width. No cutter or drawer commands. |

IPP **Automatic** reads the printer's capabilities before submitting a job. It considers PDF, PWG Raster, URF, PostScript, PCL and JPEG in that order. It can fall back to IPP 1.1 during discovery if the printer rejects IPP 2.0. It never automatically resubmits a document. For RAW and LPR, always verify any suggested driver. Choosing a language the printer cannot interpret may waste paper.

- Standard page sizes are A4 and US Letter. Some output formats have fixed dimensions. Printing is single-sided. Color depends on both the profile and device.
- The in-app picker supports one unlocked PDF or Android-decodable image at a time. Input limit is 150 MiB. Use up to 25 copies and 500 sheets, subject to memory and spool size limits. Large photos and long color jobs may need smaller batches.
- Some host-based printers need vendor firmware at power-up. PrintBridge does not install printer firmware. There is no scanning, proprietary USB-over-network client, login-based queue support or direct USB cable mode.
- If the connection resets after sending, check the printer before retrying. A transport acknowledgment cannot confirm paper output.

## Privacy

No account, analytics, ads or cloud printing service. The app requests Internet and network-state permissions for local network access. It accepts private IPv4 destinations and has no preconfigured home address. Saved profiles are local app preferences. The app uses temporary files in its private cache for selected documents and print jobs. Android's print spooler may also keep data when system printing is used.

RAW, LPR and plain IPP send unencrypted data. Use a trusted LAN. Keep print ports private. Verify the destination before sharing a sensitive file. A newly assigned IP on another Wi-Fi network could point to a different device. Use IPPS where a suitable certificate is available.

## Build a signed APK

The project uses native Java and the Android SDK command-line tools. It does not require a Gradle download. Use Linux or WSL with Bash, JDK 17 or newer, Python 3.9+, zip, [Android SDK](https://developer.android.com/tools) platform 35 and build-tools 35.0.0, and the [Eclipse Java compiler 3.38.0](https://repo.maven.apache.org/maven2/org/eclipse/jdt/ecj/3.38.0/ecj-3.38.0.jar). From the extracted project root, set the tool paths and choose your own signing password.

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
export ECJ="$HOME/Downloads/ecj-3.38.0.jar"
export STORE="$HOME/printbridge-release.p12"
read -rsp "Signing password " STORE_PASS
echo
export STORE_PASS
if [ ! -e "$STORE" ]; then
    keytool -genkeypair -keystore "$STORE" -storepass:env STORE_PASS \
      -storetype PKCS12 -keyalg RSA -keysize 3072 -alias printbridge \
      -validity 10000 -dname "CN=PrintBridge Local Release"
fi
bash build.sh
unset STORE_PASS
```

The script builds and verifies `build/PrintBridge.apk` and creates `build/PrintBridge-source.zip`. The same archive ships inside the APK. Use **Help → Licences → Save source** to extract it. Both the installed app and Android print service use `org.printbridge.client`.

Protect the keystore outside the repository and keep a private backup. Android updates require the same signer. If you switch from the provided test APK to a build signed with your own key, uninstall the test version first and enter your profiles again. Publish only the extracted source tree, then attach the APK and matching source archive to a release if desired.

## Tests

Run `bash tests/check.sh` with `ECJ` set as above. The Python tests need Pillow and PyMuPDF. The host needs libcups.so.2, Ghostscript, OpenSSL and the JDK's keytool. Local mock servers bind only to loopback and use a temporary TLS certificate. The tests check RAW, LPR, IPP, IPPS, printer rejection, capability selection, PDF page order, PWG and URF pixels, PostScript output, PCL framing and ESC/POS row widths.

Set `FOO2XQX` and optionally `FOO2ZJS` to absolute executable paths from [OpenPrinting/foo2zjs](https://github.com/OpenPrinting/foo2zjs) with JBIG-KIT 2.1 to compare four synthetic pages per HP profile. The comparison ignores the PJL timestamp.

For device checks, first build the APK. Start one disposable Android emulator, put adb on PATH, then run `bash tests/device.sh`. It loads the APK's renderers in a test process, generates sample jobs in `/data/local/tmp/printbridge-test` and pulls them to `build/device/`. It does not contact a printer. Use `python3 tests/decode.py build/device/printbridge-test/XQX.job /path/to/jbgtopbm` to inspect the XQX page.

### Contributing

Include the model, connection type, selected language, Android version and the result of a single test page. Redact network addresses, device identifiers and document contents. New printer languages belong in `Format` and the relevant writer. Keep transport logic in `Link` and `Ipp`. Add a fixture and a reader or reference comparison when possible.

## Licence

[GPL version 2 or later](COPYING). See [credits and notices](assets/NOTICE) for Pocket 1005, JBIG-KIT, foo2xqx and foo2zjs. This independent project was developed with AI assistance.
