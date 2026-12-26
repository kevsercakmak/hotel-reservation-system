package com.hotel.reservation.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Ek harici kutuphane gerektirmeden Microsoft Excel ile tam uyumlu,
 * bicimlendirilmis OOXML (.xlsx) yillik gelir ve doluluk raporu uretir.
 */
public final class ExcelRaporOlusturucu {

    private ExcelRaporOlusturucu() {
    }

    public static byte[] yillikRaporXlsxOlustur(int yil, List<Map<String, Object>> aylikOzet) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {

            ekle(zos, "[Content_Types].xml", contentTypesXml());
            ekle(zos, "_rels/.rels", rootRelsXml());
            ekle(zos, "xl/workbook.xml", workbookXml(yil));
            ekle(zos, "xl/_rels/workbook.xml.rels", workbookRelsXml());
            ekle(zos, "xl/styles.xml", stylesXml());
            ekle(zos, "xl/worksheets/sheet1.xml", sheetXml(yil, aylikOzet));

            zos.finish();
            return baos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Excel raporu olusturulamadi.", e);
        }
    }

    private static void ekle(ZipOutputStream zos, String entryName, String xml) throws IOException {
        ZipEntry entry = new ZipEntry(entryName);
        zos.putNextEntry(entry);
        zos.write(xml.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    private static String contentTypesXml() {
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
                </Types>
                """;
    }

    private static String rootRelsXml() {
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                </Relationships>
                """;
    }

    private static String workbookXml(int yil) {
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets>
                    <sheet name="%s Raporu" sheetId="1" r:id="rId1"/>
                  </sheets>
                </workbook>
                """.formatted(yil);
    }

    private static String workbookRelsXml() {
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
                </Relationships>
                """;
    }

    private static String stylesXml() {
        /*
         * cellXfs indeksleri:
         * 0  = Varsayilan
         * 1  = Baslik bandi (koyu lacivert #0B132B, altin #D4AF37, kalin 14pt, ortali)
         * 2  = Alt baslik (acik gri #F1F5F9, koyu slate #475569, italik 10pt, ortali)
         * 3  = Tablo basligi (lacivert #1C2541, beyaz, kalin 11pt, ortali, kenarlikli)
         * 4  = Veri Yil (beyaz, ortali, kenarlikli)
         * 5  = Veri Yil zebra (#F8FAFC, ortali, kenarlikli)
         * 6  = Veri Ay (beyaz, sol, kalin, kenarlikli)
         * 7  = Veri Ay zebra (#F8FAFC, sol, kalin, kenarlikli)
         * 8  = Veri Adet (beyaz, sag, #,##0, kenarlikli)
         * 9  = Veri Adet zebra (#F8FAFC, sag, #,##0, kenarlikli)
         * 10 = Veri Para (beyaz, sag, #,##0.00 "₺", kenarlikli)
         * 11 = Veri Para zebra (#F8FAFC, sag, #,##0.00 "₺", kenarlikli)
         * 12 = Veri Yuzde (beyaz, sag, 0.00"%", kenarlikli)
         * 13 = Veri Yuzde zebra (#F8FAFC, sag, 0.00"%", kenarlikli)
         * 14 = Toplam etiket (acik altin #FEF9C3, kalin, ortali, ust/alt belirgin kenarlik)
         * 15 = Toplam Adet (acik altin #FEF9C3, kalin, sag, #,##0)
         * 16 = Toplam Para (acik altin #FEF9C3, kalin, sag, #,##0.00 "₺")
         * 17 = Ortalama Yuzde (acik altin #FEF9C3, kalin, sag, 0.00"%")
         */
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <numFmts count="3">
                    <numFmt numFmtId="164" formatCode="#,##0"/>
                    <numFmt numFmtId="165" formatCode="#,##0.00 &quot;₺&quot;"/>
                    <numFmt numFmtId="166" formatCode="0.00&quot;%&quot;"/>
                  </numFmts>
                  <fonts count="6">
                    <font><sz val="11"/><name val="Calibri"/><color rgb="FF0F172A"/></font>
                    <font><b/><sz val="14"/><name val="Calibri"/><color rgb="FFD4AF37"/></font>
                    <font><i/><sz val="10"/><name val="Calibri"/><color rgb="FF475569"/></font>
                    <font><b/><sz val="11"/><name val="Calibri"/><color rgb="FFFFFFFF"/></font>
                    <font><b/><sz val="11"/><name val="Calibri"/><color rgb="FF0F172A"/></font>
                    <font><b/><sz val="11"/><name val="Calibri"/><color rgb="FF0B132B"/></font>
                  </fonts>
                  <fills count="7">
                    <fill><patternFill patternType="none"/></fill>
                    <fill><patternFill patternType="gray125"/></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FF0B132B"/><bgColor indexed="64"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFF1F5F9"/><bgColor indexed="64"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FF1C2541"/><bgColor indexed="64"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFF8FAFC"/><bgColor indexed="64"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFFEF9C3"/><bgColor indexed="64"/></patternFill></fill>
                  </fills>
                  <borders count="4">
                    <border><left/><right/><top/><bottom/><diagonal/></border>
                    <border>
                      <left style="thin"><color rgb="FFCBD5E1"/></left>
                      <right style="thin"><color rgb="FFCBD5E1"/></right>
                      <top style="thin"><color rgb="FFCBD5E1"/></top>
                      <bottom style="thin"><color rgb="FFCBD5E1"/></bottom>
                      <diagonal/>
                    </border>
                    <border>
                      <left style="thin"><color rgb="FF0B132B"/></left>
                      <right style="thin"><color rgb="FF0B132B"/></right>
                      <top style="medium"><color rgb="FF0B132B"/></top>
                      <bottom style="medium"><color rgb="FF0B132B"/></bottom>
                      <diagonal/>
                    </border>
                    <border>
                      <left style="thin"><color rgb="FFCBD5E1"/></left>
                      <right style="thin"><color rgb="FFCBD5E1"/></right>
                      <top style="medium"><color rgb="FF0B132B"/></top>
                      <bottom style="double"><color rgb="FF0B132B"/></bottom>
                      <diagonal/>
                    </border>
                  </borders>
                  <cellStyleXfs count="1">
                    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
                  </cellStyleXfs>
                  <cellXfs count="18">
                    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
                    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="3" fillId="4" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>
                    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="0" fillId="5" borderId="1" xfId="0" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="4" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="4" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
                    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="164" fontId="0" fillId="5" borderId="1" xfId="0" applyNumberFormat="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="165" fontId="0" fillId="5" borderId="1" xfId="0" applyNumberFormat="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="166" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="166" fontId="0" fillId="5" borderId="1" xfId="0" applyNumberFormat="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="5" fillId="6" borderId="3" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
                    <xf numFmtId="164" fontId="5" fillId="6" borderId="3" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="165" fontId="5" fillId="6" borderId="3" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="166" fontId="5" fillId="6" borderId="3" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                  </cellXfs>
                </styleSheet>
                """;
    }

    private static String sheetXml(int yil, List<Map<String, Object>> aylikOzet) {
        StringBuilder sb = new StringBuilder();
        String olusturmaZamani = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"));

        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");
        sb.append("<sheetViews><sheetView workbookViewId=\"0\" showGridLines=\"1\"><pane ySplit=\"4\" topLeftCell=\"A5\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>");
        sb.append("<cols>");
        sb.append("<col min=\"1\" max=\"1\" width=\"12\" customWidth=\"1\"/>");
        sb.append("<col min=\"2\" max=\"2\" width=\"18\" customWidth=\"1\"/>");
        sb.append("<col min=\"3\" max=\"3\" width=\"24\" customWidth=\"1\"/>");
        sb.append("<col min=\"4\" max=\"4\" width=\"24\" customWidth=\"1\"/>");
        sb.append("<col min=\"5\" max=\"5\" width=\"22\" customWidth=\"1\"/>");
        sb.append("</cols>");
        sb.append("<sheetData>");

        // Satir 1: Baslik bandi
        sb.append("<row r=\"1\" ht=\"32\" customHeight=\"1\">");
        sb.append(metinHucre("A1", 1, "GRAND AURELIA HOTEL — " + yil + " YILLIK GELİR VE DOLULUK RAPORU"));
        sb.append("<c r=\"B1\" s=\"1\"/><c r=\"C1\" s=\"1\"/><c r=\"D1\" s=\"1\"/><c r=\"E1\" s=\"1\"/>");
        sb.append("</row>");

        // Satir 2: Alt baslik
        sb.append("<row r=\"2\" ht=\"20\" customHeight=\"1\">");
        sb.append(metinHucre("A2", 2, "Oluşturulma Tarihi: " + olusturmaZamani));
        sb.append("<c r=\"B2\" s=\"2\"/><c r=\"C2\" s=\"2\"/><c r=\"D2\" s=\"2\"/><c r=\"E2\" s=\"2\"/>");
        sb.append("</row>");

        // Satir 3: Bosluk
        sb.append("<row r=\"3\" ht=\"10\" customHeight=\"1\"/>");

        // Satir 4: Tablo basliklari
        sb.append("<row r=\"4\" ht=\"26\" customHeight=\"1\">");
        sb.append(metinHucre("A4", 3, "Yıl"));
        sb.append(metinHucre("B4", 3, "Ay"));
        sb.append(metinHucre("C4", 3, "Toplam Rezervasyon"));
        sb.append(metinHucre("D4", 3, "Toplam Gelir (₺)"));
        sb.append(metinHucre("E4", 3, "Doluluk Oranı (%)"));
        sb.append("</row>");

        long toplamRez = 0;
        BigDecimal toplamGelir = BigDecimal.ZERO;
        BigDecimal toplamDoluluk = BigDecimal.ZERO;
        int rowNum = 5;
        int satirSayisi = 0;

        if (aylikOzet != null) {
            for (Map<String, Object> item : aylikOzet) {
                boolean zebra = (satirSayisi % 2 == 1);
                String ayAdi = item.get("ayAdi") != null ? String.valueOf(item.get("ayAdi")) : "";
                long rezSayisi = toLong(item.get("toplamRezervasyon"));
                BigDecimal gelir = toBigDecimal(item.get("toplamGelir"));
                BigDecimal doluluk = toBigDecimal(item.get("dolulukOrani"));

                toplamRez += rezSayisi;
                toplamGelir = toplamGelir.add(gelir);
                toplamDoluluk = toplamDoluluk.add(doluluk);

                sb.append("<row r=\"").append(rowNum).append("\" ht=\"21\" customHeight=\"1\">");
                sb.append(sayiHucre("A" + rowNum, zebra ? 5 : 4, String.valueOf(yil)));
                sb.append(metinHucre("B" + rowNum, zebra ? 7 : 6, ayAdi));
                sb.append(sayiHucre("C" + rowNum, zebra ? 9 : 8, String.valueOf(rezSayisi)));
                sb.append(sayiHucre("D" + rowNum, zebra ? 11 : 10, formatDecimal(gelir)));
                sb.append(sayiHucre("E" + rowNum, zebra ? 13 : 12, formatDecimal(doluluk)));
                sb.append("</row>");

                rowNum++;
                satirSayisi++;
            }
        }

        int sonVeriSatiri = Math.max(5, rowNum - 1);
        BigDecimal ortDoluluk = satirSayisi > 0
                ? toplamDoluluk.divide(BigDecimal.valueOf(satirSayisi), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        // Toplam / Ortalama satiri
        sb.append("<row r=\"").append(rowNum).append("\" ht=\"24\" customHeight=\"1\">");
        sb.append(metinHucre("A" + rowNum, 14, "TOPLAM / ORTALAMA"));
        sb.append("<c r=\"B").append(rowNum).append("\" s=\"14\"/>");
        sb.append(formulHucre("C" + rowNum, 15, "SUM(C5:C" + sonVeriSatiri + ")", String.valueOf(toplamRez)));
        sb.append(formulHucre("D" + rowNum, 16, "SUM(D5:D" + sonVeriSatiri + ")", formatDecimal(toplamGelir)));
        sb.append(formulHucre("E" + rowNum, 17, "AVERAGE(E5:E" + sonVeriSatiri + ")", formatDecimal(ortDoluluk)));
        sb.append("</row>");

        sb.append("</sheetData>");
        sb.append("<mergeCells count=\"3\">");
        sb.append("<mergeCell ref=\"A1:E1\"/>");
        sb.append("<mergeCell ref=\"A2:E2\"/>");
        sb.append("<mergeCell ref=\"A").append(rowNum).append(":B").append(rowNum).append("\"/>");
        sb.append("</mergeCells>");
        sb.append("</worksheet>");
        return sb.toString();
    }

    private static String metinHucre(String ref, int style, String deger) {
        return "<c r=\"" + ref + "\" s=\"" + style + "\" t=\"inlineStr\"><is><t>" + xmlEscape(deger) + "</t></is></c>";
    }

    private static String sayiHucre(String ref, int style, String deger) {
        return "<c r=\"" + ref + "\" s=\"" + style + "\" t=\"n\"><v>" + deger + "</v></c>";
    }

    private static String formulHucre(String ref, int style, String formul, String cachedValue) {
        return "<c r=\"" + ref + "\" s=\"" + style + "\"><f>" + xmlEscape(formul) + "</f><v>" + cachedValue + "</v></c>";
    }

    private static String xmlEscape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    private static long toLong(Object val) {
        if (val == null) return 0L;
        if (val instanceof Number n) return n.longValue();
        try {
            return Long.parseLong(val.toString().trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static BigDecimal toBigDecimal(Object val) {
        if (val == null) return BigDecimal.ZERO;
        if (val instanceof BigDecimal bd) return bd;
        try {
            return new BigDecimal(val.toString().trim());
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    private static String formatDecimal(BigDecimal val) {
        return val.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
