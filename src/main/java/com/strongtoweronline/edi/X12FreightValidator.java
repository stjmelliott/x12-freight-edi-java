package com.strongtoweronline.edi;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Zero-runtime-dependency ANSI ASC X12 freight EDI parser and structural validator
 * supporting 204, 990, 214, 210, 997, and 322 motor carrier and intermodal transactions.
 *
 * Published by Strong Tower Consulting, LLC (https://strongtoweronline.com/).
 */
public final class X12FreightValidator {

    public record Issue(String severity, String code, String message) {}

    public record Segment(int index, String id, List<String> elements) {}

    public record ValidationResult(
            boolean valid,
            String transactionSet,
            String elementSeparator,
            String segmentTerminator,
            int segmentCount,
            List<Segment> segments,
            List<Issue> issues) {
        public long errorCount() {
            return issues.stream().filter(i -> "error".equals(i.severity())).count();
        }
    }

    private static final Map<String, List<String>> MANDATORY = Map.of(
            "204", List.of("ISA", "GS", "ST", "B2", "B2A", "S5", "SE", "GE", "IEA"),
            "990", List.of("ISA", "GS", "ST", "B1", "SE", "GE", "IEA"),
            "214", List.of("ISA", "GS", "ST", "B10", "AT7", "SE", "GE", "IEA"),
            "210", List.of("ISA", "GS", "ST", "B3", "L3", "SE", "GE", "IEA"),
            "997", List.of("ISA", "GS", "ST", "AK1", "AK9", "SE", "GE", "IEA"),
            "322", List.of("ISA", "GS", "ST", "Q5", "N7", "SE", "GE", "IEA")
    );

    private X12FreightValidator() {}

    public static String sample204() {
        return "ISA*00*          *00*          *ZZ*SHIPPER01      *ZZ*CARRIER01      *261205*1200*U*00401*000000101*0*P*:~"
                + "GS*SM*SHIPPER01*CARRIER01*20261205*1200*101*X*004010~"
                + "ST*204*0001~B2**SCAC**LOAD202601**PP~B2A*00*LT~L11*PO99881*PO~"
                + "S5*1*LD~N1*SH*MIDWEST DISTRIBUTION~S5*2*UL~N1*CN*IOWA FREIGHT HUB~"
                + "L3*42000*G***245000~SE*10*0001~GE*1*101~IEA*1*000000101~";
    }

    public static ValidationResult validate(String payload) {
        String raw = payload == null ? "" : payload.trim();
        List<Issue> issues = new ArrayList<>();
        List<Segment> segments = new ArrayList<>();

        if (!raw.startsWith("ISA") || raw.length() < 4) {
            issues.add(new Issue("error", "MISSING_ISA", "Payload must start with an ISA header."));
            return new ValidationResult(false, null, "*", "~", 0, segments, issues);
        }

        String elemSep = String.valueOf(raw.charAt(3));
        String segTerm = raw.length() >= 106 ? String.valueOf(raw.charAt(105)) : "~";

        String[] rawSegs = raw.split(Pattern.quote(segTerm));
        Set<String> seen = new HashSet<>();
        Segment isa = null, iea = null, gs = null, ge = null, st = null, se = null;

        for (String s : rawSegs) {
            String clean = s.replaceAll("^[\r\n]+|[\r\n]+$", "").trim();
            if (clean.isEmpty()) continue;
            List<String> elems = List.of(clean.split(Pattern.quote(elemSep), -1));
            Segment seg = new Segment(segments.size() + 1, elems.get(0), elems);
            segments.add(seg);
            seen.add(seg.id());
            switch (seg.id()) {
                case "ISA" -> { if (isa == null) isa = seg; }
                case "IEA" -> iea = seg;
                case "GS" -> { if (gs == null) gs = seg; }
                case "GE" -> ge = seg;
                case "ST" -> { if (st == null) st = seg; }
                case "SE" -> se = seg;
                default -> {}
            }
        }

        String txSet = (st != null && st.elements().size() > 1) ? st.elements().get(1).trim() : null;
        if (txSet == null || txSet.isEmpty()) {
            issues.add(new Issue("error", "MISSING_ST", "Missing ST transaction set header."));
        } else if (MANDATORY.containsKey(txSet)) {
            for (String req : MANDATORY.get(txSet)) {
                if (!seen.contains(req)) {
                    issues.add(new Issue("error", "MISSING_" + req, "Missing required segment " + req + " for X12 " + txSet + "."));
                }
            }
        }

        if (isa != null && iea != null && isa.elements().size() > 13 && iea.elements().size() > 2) {
            if (!isa.elements().get(13).trim().equals(iea.elements().get(2).trim())) {
                issues.add(new Issue("error", "ISA_IEA_CONTROL_MISMATCH", "ISA13 does not match IEA02."));
            }
        }
        if (gs != null && ge != null && gs.elements().size() > 6 && ge.elements().size() > 2) {
            if (!gs.elements().get(6).trim().equals(ge.elements().get(2).trim())) {
                issues.add(new Issue("error", "GS_GE_CONTROL_MISMATCH", "GS06 does not match GE02."));
            }
        }
        if (st != null && se != null) {
            if (st.elements().size() > 2 && se.elements().size() > 2
                    && !st.elements().get(2).trim().equals(se.elements().get(2).trim())) {
                issues.add(new Issue("error", "ST_SE_CONTROL_MISMATCH", "ST02 does not match SE02."));
            }
            if (se.elements().size() > 1) {
                try {
                    int declared = Integer.parseInt(se.elements().get(1).trim());
                    int actual = se.index() - st.index() + 1;
                    if (declared != actual) {
                        issues.add(new Issue("error", "SE01_SEGMENT_COUNT_MISMATCH",
                                "SE01 declares " + declared + " segments but actual count is " + actual + "."));
                    }
                } catch (NumberFormatException ignored) {}
            }
        }

        boolean valid = issues.stream().noneMatch(i -> "error".equals(i.severity()));
        return new ValidationResult(valid, txSet, elemSep, segTerm, segments.size(), segments, issues);
    }
}
