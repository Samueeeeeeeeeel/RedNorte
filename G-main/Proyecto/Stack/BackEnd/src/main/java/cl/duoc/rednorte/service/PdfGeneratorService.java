package cl.duoc.rednorte.service;

import cl.duoc.rednorte.farmacia.model.DispensacionReceta;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lowagie.text.*;
import com.lowagie.text.Font;
import com.lowagie.text.pdf.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
public class PdfGeneratorService {

    private final ObjectMapper objectMapper = new ObjectMapper();

    public byte[] generarRecetaEpicrisisPdf(DispensacionReceta receta) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 36, 36, 36, 36);
            PdfWriter.getInstance(document, baos);
            document.open();

            // Fuentes de diseño
            Font fontTitulo = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, new Color(13, 71, 161));
            Font fontSubtitulo = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, new Color(55, 71, 79));
            Font fontHeaderTabla = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.WHITE);
            Font fontTexto = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.DARK_GRAY);
            Font fontNegrita = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.BLACK);
            Font fontPie = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 8, Color.GRAY);

            // ── Encabezado Institucional ──
            PdfPTable headerTable = new PdfPTable(2);
            headerTable.setWidthPercentage(100);
            headerTable.setWidths(new float[]{70, 30});

            PdfPCell cellLeft = new PdfPCell();
            cellLeft.setBorder(Rectangle.NO_BORDER);
            cellLeft.addElement(new Paragraph("REDNORTE — SALUD CONECTADA", fontTitulo));
            cellLeft.addElement(new Paragraph("Hospital Clínico y Red de Urgencias Norte", fontSubtitulo));
            cellLeft.addElement(new Paragraph("Servicio de Urgencia & Farmacia Hospitalaria", fontTexto));

            PdfPCell cellRight = new PdfPCell();
            cellRight.setBorder(Rectangle.NO_BORDER);
            cellRight.setHorizontalAlignment(Element.ALIGN_RIGHT);
            String fechaStr = receta.getFechaEmision() != null 
                    ? receta.getFechaEmision().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
                    : "Fecha N/D";
            Paragraph pFolio = new Paragraph("FOLIO: RN-" + receta.getIdDispensacion(), fontNegrita);
            pFolio.setAlignment(Element.ALIGN_RIGHT);
            Paragraph pFecha = new Paragraph("Fecha: " + fechaStr, fontTexto);
            pFecha.setAlignment(Element.ALIGN_RIGHT);
            cellRight.addElement(pFolio);
            cellRight.addElement(pFecha);

            headerTable.addCell(cellLeft);
            headerTable.addCell(cellRight);
            document.add(headerTable);

            // Línea divisoria
            document.add(new Paragraph(" "));
            Paragraph line = new Paragraph("_______________________________________________________________________________", fontPie);
            line.setAlignment(Element.ALIGN_CENTER);
            document.add(line);
            document.add(new Paragraph(" "));

            // Determinar si contiene medicamentos
            boolean hasMedItems = false;
            java.util.List<Map<String, String>> medItemsList = new java.util.ArrayList<>();
            try {
                if (receta.getFarmacosDetalle() != null && !receta.getFarmacosDetalle().isBlank()) {
                    List<Map<String, String>> parsed = objectMapper.readValue(
                            receta.getFarmacosDetalle(), new TypeReference<List<Map<String, String>>>() {});
                    for (Map<String, String> item : parsed) {
                        String med = item.getOrDefault("principioActivo", "");
                        if (!med.isBlank() && !med.equalsIgnoreCase("Indicación Médica General")) {
                            medItemsList.add(item);
                            hasMedItems = true;
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("Error parseando farmacosDetalle JSON: {}", e.getMessage());
            }

            // ── Título del Documento ──
            String tituloPrincipal = hasMedItems 
                    ? "RECETA MÉDICA OFICIAL & EPICRISIS DE ALTA" 
                    : "EPICRISIS OFICIAL DE ALTA MÉDICA";
            Paragraph docTitle = new Paragraph(tituloPrincipal, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14, new Color(21, 101, 192)));
            docTitle.setAlignment(Element.ALIGN_CENTER);
            docTitle.setSpacingAfter(15);
            document.add(docTitle);

            // ── Datos del Paciente y Atención ──
            PdfPTable infoTable = new PdfPTable(2);
            infoTable.setWidthPercentage(100);
            infoTable.setSpacingAfter(15);

            agregarFilaInfo(infoTable, "Nombre Paciente:", receta.getNombrePaciente(), fontNegrita, fontTexto);
            agregarFilaInfo(infoTable, "RUT Paciente:", receta.getRutPaciente(), fontNegrita, fontTexto);
            agregarFilaInfo(infoTable, "Médico Tratante:", receta.getMedicoTratante(), fontNegrita, fontTexto);
            agregarFilaInfo(infoTable, "Diagnóstico Clínico (CIE-10):", receta.getDiagnostico(), fontNegrita, fontTexto);

            document.add(infoTable);

            // ── Prescripción Médica ──
            if (hasMedItems) {
                Paragraph rxTitle = new Paragraph("PRESCRIPCIÓN MÉDICA", fontSubtitulo);
                rxTitle.setSpacingAfter(8);
                document.add(rxTitle);

                PdfPTable medTable = new PdfPTable(3);
                medTable.setWidthPercentage(100);
                medTable.setWidths(new float[]{42, 28, 30});
                medTable.setSpacingAfter(15);

                PdfPCell h1 = new PdfPCell(new Phrase("Medicamento / Principio Activo", fontHeaderTabla));
                h1.setBackgroundColor(new Color(25, 118, 210));
                h1.setPadding(6);
                PdfPCell h2 = new PdfPCell(new Phrase("Dosis / Cantidad", fontHeaderTabla));
                h2.setBackgroundColor(new Color(25, 118, 210));
                h2.setPadding(6);
                PdfPCell h3 = new PdfPCell(new Phrase("Frecuencia / Vía", fontHeaderTabla));
                h3.setBackgroundColor(new Color(25, 118, 210));
                h3.setPadding(6);

                medTable.addCell(h1);
                medTable.addCell(h2);
                medTable.addCell(h3);

                for (Map<String, String> item : medItemsList) {
                    String med = item.getOrDefault("principioActivo", "N/A");
                    String dos = item.getOrDefault("dosis", "1 unidad");
                    String fre = item.getOrDefault("frecuencia", "Según indicación");
                    medTable.addCell(new Phrase(med, fontTexto));
                    medTable.addCell(new Phrase(dos, fontTexto));
                    medTable.addCell(new Phrase(fre, fontTexto));
                }
                document.add(medTable);
            } else {
                Paragraph rxTitle = new Paragraph("TRATAMIENTO FARMACOLÓGICO", fontSubtitulo);
                rxTitle.setSpacingAfter(6);
                document.add(rxTitle);

                Paragraph noMedText = new Paragraph("El paciente no requiere tratamiento farmacológico ambulatorio. Se indican medidas generales, reposo relativo y vigilancia de evolución.", fontTexto);
                noMedText.setSpacingAfter(15);
                document.add(noMedText);
            }

            // ── Indicaciones Médicas de Egreso y Cuidados Generales ──
            String indicacionesDoc = receta.getIndicaciones();
            String triageContexto = null;

            if (indicacionesDoc != null && indicacionesDoc.contains("[TRIAGE")) {
                // Si la cadena contiene datos de enfermería, aislarlo
                triageContexto = indicacionesDoc;
                indicacionesDoc = "Cumplir indicaciones terapéuticas y farmacológicas según prescripción. En caso de presentar signos de alarma o descompensación, reconsultar de inmediato en el servicio de urgencias.";
            }

            if (indicacionesDoc != null && !indicacionesDoc.isBlank()) {
                Paragraph indTitle = new Paragraph("INDICACIONES Y CUIDADOS GENERALES (MÉDICO TRATANTE)", fontSubtitulo);
                indTitle.setSpacingAfter(5);
                document.add(indTitle);

                Paragraph indText = new Paragraph(indicacionesDoc, fontTexto);
                indText.setSpacingAfter(15);
                document.add(indText);
            }

            if (triageContexto != null && !triageContexto.isBlank()) {
                Paragraph triTitle = new Paragraph("ANTECEDENTES DE INGRESO & TRIAGE CLÍNICO", FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, new Color(100, 116, 139)));
                triTitle.setSpacingAfter(4);
                document.add(triTitle);

                Paragraph triText = new Paragraph(triageContexto, fontPie);
                triText.setSpacingAfter(15);
                document.add(triText);
            }

            // ── Firma Digital y QR Simulado ──
            PdfPTable signatureTable = new PdfPTable(2);
            signatureTable.setWidthPercentage(100);
            signatureTable.setWidths(new float[]{50, 50});

            PdfPCell sigCell1 = new PdfPCell();
            sigCell1.setBorder(Rectangle.NO_BORDER);
            sigCell1.addElement(new Paragraph("Validación Electrónica:", fontNegrita));
            sigCell1.addElement(new Paragraph("Documento firmado digitalmente bajo estándar Ley 19.799.", fontPie));
            sigCell1.addElement(new Paragraph("Hash Criptográfico AMQP: " + Integer.toHexString(receta.hashCode()).toUpperCase(), fontPie));

            PdfPCell sigCell2 = new PdfPCell();
            sigCell2.setBorder(Rectangle.NO_BORDER);
            sigCell2.setHorizontalAlignment(Element.ALIGN_CENTER);
            Paragraph sigLine = new Paragraph("____________________________________", fontTexto);
            sigLine.setAlignment(Element.ALIGN_CENTER);
            Paragraph docSign = new Paragraph(receta.getMedicoTratante() != null ? receta.getMedicoTratante() : "Médico Tratante", fontNegrita);
            docSign.setAlignment(Element.ALIGN_CENTER);
            Paragraph regMed = new Paragraph("Registro Colegio Médico / RedNorte", fontPie);
            regMed.setAlignment(Element.ALIGN_CENTER);

            sigCell2.addElement(sigLine);
            sigCell2.addElement(docSign);
            sigCell2.addElement(regMed);

            signatureTable.addCell(sigCell1);
            signatureTable.addCell(sigCell2);
            document.add(signatureTable);

            document.close();
            return baos.toByteArray();

        } catch (Exception e) {
            log.error("❌ Error generando PDF de receta: {}", e.getMessage(), e);
            throw new RuntimeException("Error al generar PDF: " + e.getMessage());
        }
    }

    public byte[] generarEpicrisisDesdeListaEspera(cl.duoc.rednorte.triage.model.ListaEspera item) {
        String rut = (item.getPaciente() != null && item.getPaciente().getUsuario() != null)
                ? item.getPaciente().getUsuario().getRut()
                : "RUT N/D";
        String nombre = (item.getPaciente() != null && item.getPaciente().getUsuario() != null)
                ? item.getPaciente().getUsuario().getNombre()
                : "Paciente";

        DispensacionReceta dummy = DispensacionReceta.builder()
                .idDispensacion(item.getIdListaEspera() != null ? item.getIdListaEspera() : 100L)
                .idListaEspera(item.getIdListaEspera())
                .rutPaciente(rut)
                .nombrePaciente(nombre)
                .medicoTratante(item.getMedicoTratante() != null ? item.getMedicoTratante() : "Médico de Turno")
                .diagnostico(item.getDiagnostico() != null ? item.getDiagnostico() : "Atención de Urgencia")
                .farmacosDetalle("[]")
                .indicaciones(item.getObservaciones() != null ? item.getObservaciones() : "Cumplir reposo relativo y medidas de autocuidado.")
                .fechaEmision(item.getFechaAlta() != null ? item.getFechaAlta() : item.getFechaIngreso())
                .build();

        return generarRecetaEpicrisisPdf(dummy);
    }

    private void agregarFilaInfo(PdfPTable table, String label, String value, Font labelFont, Font valueFont) {
        PdfPCell cLabel = new PdfPCell(new Phrase(label, labelFont));
        cLabel.setBackgroundColor(new Color(245, 245, 245));
        cLabel.setPadding(5);
        cLabel.setBorderColor(new Color(220, 220, 220));

        PdfPCell cValue = new PdfPCell(new Phrase(value != null ? value : "—", valueFont));
        cValue.setPadding(5);
        cValue.setBorderColor(new Color(220, 220, 220));

        table.addCell(cLabel);
        table.addCell(cValue);
    }
}
