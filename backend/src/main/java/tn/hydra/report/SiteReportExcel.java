package tn.hydra.report;

import tn.hydra.common.ExcelTable;
import tn.hydra.common.ExcelTable.Table;
import tn.hydra.field.ReportPeriod;
import tn.hydra.field.SiteMonth;
import tn.hydra.field.SiteMonth.Page;
import tn.hydra.field.SiteMonth.Piece;
import tn.hydra.report.ReportColumns.Shown;
import tn.hydra.report.SiteReport.Report;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** T376: the report in Excel. « Travaux » is the table of the page; « Jour par jour » has the lines that make it: their sum is the same number. */
final class SiteReportExcel {

    private SiteReportExcel() {}

    static byte[] write(Report report, ReportPeriod period) {
        Page p = report.page();
        List<Shown> columns = report.columns();
        Map<String, Table> sheets = new LinkedHashMap<>();
        List<Object[]> works = new ArrayList<>();
        p.works().forEach(w -> works.add(columns.stream().map(c -> c.key().of(w)).toArray()));
        sheets.put("Travaux", new Table(columns.stream().map(Shown::label).toArray(String[]::new), works));
        sheets.put("Jour par jour", pieces(p.pieces()));
        if (!p.waits().isEmpty()) sheets.put("À vérifier, pas compté", pieces(p.waits()));
        List<Object[]> hours = new ArrayList<>();
        p.hours().forEach(h -> hours.add(new Object[] {"PEOPLE".equals(h.kind()) ? "Personnes" : "Engins", h.name(), h.hours()}));
        sheets.put("Personnes et engins", new Table(new String[] {"Type", "Métier ou engin", "Heures"}, hours));
        if (!period.oneDay()) {
            List<Object[]> days = new ArrayList<>();
            report.said().days().forEach(d -> days.add(new Object[] {d.day(), d.peopleHours(), d.machineHours()}));
            sheets.put("Heures par jour", new Table(new String[] {"Jour", "Heures de travail", "Heures d'engins"}, days));
        }
        List<Object[]> said = new ArrayList<>();
        report.said().conditions().forEach(c -> c.days().forEach(d -> said.add(new Object[] {d, "Dit par le chantier", c.label()})));
        report.said().idle().forEach(x -> x.days().forEach(d -> said.add(new Object[] {d, x.name(), x.reason()})));
        sheets.put("Pluie, pannes, conditions", new Table(new String[] {"Jour", "Qui ou quoi", "Ce qui est dit"}, said));
        List<Object[]> stops = new ArrayList<>();
        p.stops().forEach(s -> stops.add(new Object[] {s.cause(), s.place(), s.from(), s.to(), s.days()}));
        sheets.put("Arrêts", new Table(new String[] {"Cause", "Où", "Depuis le", "Jusqu'au", "Jours dans ce rapport"}, stops));
        if (p.tests() != null) {
            List<Object[]> tests = new ArrayList<>();
            p.tests().forEach(t -> tests.add(new Object[] {t.day(), t.name(), t.article(), t.conform() ? "Conforme" : "Non conforme"}));
            sheets.put("Essais", new Table(new String[] {"Jour", "Essai", "Article", "Résultat"}, tests));
        }
        if (p.materials() != null) {
            List<Object[]> in = new ArrayList<>();
            p.materials().forEach(m -> in.add(new Object[] {m.item(), m.unit(), m.quantity()}));
            sheets.put("Matériel reçu", new Table(new String[] {"Article de stock", "Unité", "Quantité"}, in));
        }
        return ExcelTable.write(sheets);
    }

    private static Table pieces(List<Piece> all) {
        List<Object[]> rows = new ArrayList<>();
        for (SiteMonth.Piece x : all) rows.add(new Object[] {x.day(), x.number(), x.article(), x.where(), x.unit(), x.quantity()});
        return new Table(new String[] {"Jour", "N° de prix", "Article", "Où", "Unité", "Quantité"}, rows);
    }
}
