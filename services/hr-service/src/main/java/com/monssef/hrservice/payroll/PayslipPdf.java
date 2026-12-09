package com.monssef.hrservice.payroll;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.monssef.hrservice.config.SchedulingConfig;
import com.monssef.hrservice.employee.Employee;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;

/**
 * A payslip as a one-page PDF, in French. Built from the stored payslip only: the amounts are those calculated
 * when it was generated. Reads the employee's position and department, so it runs inside a transaction.
 */
@Component
public class PayslipPdf {

    private static final Font TITLE = new Font(Font.HELVETICA, 18, Font.BOLD);
    private static final Font HEADING = new Font(Font.HELVETICA, 11, Font.BOLD);
    private static final Font TEXT = new Font(Font.HELVETICA, 10);
    private static final Font BOLD = new Font(Font.HELVETICA, 10, Font.BOLD);
    private static final Font NOTE = new Font(Font.HELVETICA, 8, Font.ITALIC, Color.DARK_GRAY);
    private static final Color SHADE = new Color(235, 235, 235);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public byte[] render(Payslip payslip) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 48, 48, 48, 48);
        PdfWriter.getInstance(document, out);
        document.open();

        Paragraph title = new Paragraph("Bulletin de paie", TITLE);
        title.setAlignment(Element.ALIGN_CENTER);
        document.add(title);
        Paragraph period = new Paragraph(period(payslip), HEADING);
        period.setAlignment(Element.ALIGN_CENTER);
        period.setSpacingAfter(16);
        document.add(period);

        Employee employee = payslip.getEmployee();
        PdfPTable identity = table();
        row(identity, "Employé", employee.getFullName());
        row(identity, "Matricule", employee.getEmployeeNumber());
        row(identity, "Poste", employee.getPosition().getTitle());
        row(identity, "Département", employee.getPosition().getDepartment().getName());
        row(identity, "Date d'embauche", employee.getHireDate().format(DATE));
        row(identity, "Contrat", payslip.getContract().getType().name());
        row(identity, "Personnes à charge", String.valueOf(payslip.getDependents()));
        document.add(identity);

        document.add(heading("Salaire et retenues"));
        PdfPTable salary = table();
        row(salary, "Salaire de base brut", money(payslip.getGrossSalary()));
        row(salary, "CNSS salariale", "- " + money(payslip.getCnssEmployee()));
        row(salary, "AMO salariale", "- " + money(payslip.getAmoEmployee()));
        row(salary, "Frais professionnels (déduits du revenu imposable)", money(payslip.getProfessionalExpenses()));
        row(salary, "Salaire net imposable", money(payslip.getTaxableIncome()));
        row(salary, "Réduction pour charges de famille", money(payslip.getFamilyDeduction()));
        row(salary, "Impôt sur le revenu (IR)", "- " + money(payslip.getIncomeTax()));
        total(salary, "Net à payer", money(payslip.getNetSalary()));
        document.add(salary);

        document.add(heading("Charges patronales"));
        PdfPTable employer = table();
        row(employer, "CNSS patronale (allocations familiales et formation professionnelle comprises)",
                money(payslip.getCnssEmployer()));
        row(employer, "AMO patronale", money(payslip.getAmoEmployer()));
        total(employer, "Coût employeur", money(payslip.getEmployerCost()));
        document.add(employer);

        Paragraph note = new Paragraph("Montants calculés avec les taux, plafonds et barèmes configurés dans "
                + "hr-service, à vérifier avec la réglementation marocaine en vigueur. Bulletin généré le "
                + DATE.format(payslip.getCreatedAt().atZone(SchedulingConfig.ZONE))
                + " par " + payslip.getGeneratedBy() + ".", NOTE);
        note.setSpacingBefore(24);
        document.add(note);

        document.close();
        return out.toByteArray();
    }

    // "bulletin-E-0042-2026-12.pdf"
    public static String fileName(Payslip payslip) {
        return "bulletin-%s-%d-%02d.pdf".formatted(payslip.getEmployee().getEmployeeNumber(), payslip.getYear(),
                payslip.getMonth());
    }

    private static String period(Payslip payslip) {
        String month = payslip.getPeriod().getMonth().getDisplayName(TextStyle.FULL, Locale.FRENCH);
        return Character.toUpperCase(month.charAt(0)) + month.substring(1) + " " + payslip.getYear();
    }

    // 10 000,00 MAD: a plain space between the thousands, which the standard PDF fonts all have
    static String money(BigDecimal amount) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.FRENCH);
        symbols.setGroupingSeparator(' ');
        symbols.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.00", symbols).format(amount) + " MAD";
    }

    private static Paragraph heading(String text) {
        Paragraph heading = new Paragraph(text, HEADING);
        heading.setSpacingBefore(16);
        heading.setSpacingAfter(6);
        return heading;
    }

    private static PdfPTable table() {
        PdfPTable table = new PdfPTable(new float[]{3, 1.4f});
        table.setWidthPercentage(100);
        return table;
    }

    private static void row(PdfPTable table, String label, String value) {
        table.addCell(cell(label, TEXT, Element.ALIGN_LEFT, null));
        table.addCell(cell(value, TEXT, Element.ALIGN_RIGHT, null));
    }

    private static void total(PdfPTable table, String label, String value) {
        table.addCell(cell(label, BOLD, Element.ALIGN_LEFT, SHADE));
        table.addCell(cell(value, BOLD, Element.ALIGN_RIGHT, SHADE));
    }

    private static PdfPCell cell(String text, Font font, int alignment, Color background) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setHorizontalAlignment(alignment);
        cell.setPadding(5);
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderColor(Color.LIGHT_GRAY);
        if (background != null) {
            cell.setBackgroundColor(background);
        }
        return cell;
    }
}
