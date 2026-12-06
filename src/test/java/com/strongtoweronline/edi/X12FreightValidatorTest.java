package com.strongtoweronline.edi;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class X12FreightValidatorTest {

    @Test
    void validatesSample204Cleanly() {
        var res = X12FreightValidator.validate(X12FreightValidator.sample204());
        assertTrue(res.valid());
        assertEquals("204", res.transactionSet());
        assertEquals(14, res.segmentCount());
        assertEquals(0, res.errorCount());
    }

    @Test
    void rejectsMissingIsa() {
        var res = X12FreightValidator.validate("ST*204*0001~SE*2*0001~");
        assertFalse(res.valid());
        assertEquals("MISSING_ISA", res.issues().get(0).code());
    }

    @Test
    void detectsControlMismatchesAndSegmentCount() {
        String bad = "ISA*00*          *00*          *ZZ*SHIPPER01      *ZZ*CARRIER01      *261205*1200*U*00401*000000101*0*P*:~"
                + "GS*SM*SHIPPER01*CARRIER01*20261205*1200*101*X*004010~"
                + "ST*204*0001~B2**SCAC**L1**PP~B2A*00*LT~S5*1*LD~SE*99*9999~GE*1*102~IEA*1*000000999~";
        var res = X12FreightValidator.validate(bad);
        assertFalse(res.valid());
        assertTrue(res.errorCount() >= 4);
    }
}
