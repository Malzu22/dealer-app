package com.alzu.dealer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.Random;

/** The phone's deal math against the website's own web/js/logic.js, on many made-up deals. Needs node. */
public class ParityTest {
    private static final int DEALS = 5000;

    private static double cents(Random r, int max) {
        return r.nextInt(3) == 0 ? 0 : r.nextInt(max * 100) / 100.0;
    }

    private static JSONObject deal(Random r) throws Exception {
        JSONObject d = new JSONObject();
        String[] types = {"cash", "finance", "bhph", "bhph", "wholesale"};
        d.put("type", types[r.nextInt(types.length)]);
        d.put("price", r.nextInt(20) == 0 ? 0 : r.nextInt(4500000) / 100.0);
        d.put("doc_fee", cents(r, 400));
        d.put("tax_rate", new double[]{6.25, 0, 8.125, 6.25}[r.nextInt(4)]);
        d.put("inv_tax_rate", new double[]{0, 0.2077, 0.1935, 0.25}[r.nextInt(4)]);
        d.put("title_fees", cents(r, 300));
        for (String[] f : Finance.FEE_LINES) if (r.nextInt(3) == 0) d.put(f[0], cents(r, 120));
        d.put("service_contract", cents(r, 3000));
        d.put("gap", cents(r, 900));
        d.put("other_fees", cents(r, 500));
        d.put("trade_allowance", cents(r, 15000));
        d.put("trade_payoff", cents(r, 15000));
        d.put("cash_down", cents(r, 6000));
        d.put("apr", new double[]{0, 8.99, 18, 21, 25.5, 12.375}[r.nextInt(6)]);
        d.put("term", r.nextInt(12) == 0 ? 0 : 1 + r.nextInt(160));
        d.put("frequency", Finance.FREQ_KEYS[r.nextInt(4)]);
        if (r.nextInt(3) == 0) d.put("target_payment", 50 + r.nextInt(60000) / 100.0);
        d.put("back_gross", cents(r, 2000));
        String[] taxes = {"", "", "deferred", "out_of_state", "resale", "something_new"}, vit = {"", "", "MV", "FL", "DL", "SS"};
        if (r.nextInt(4) > 0) d.put("tax_status", taxes[r.nextInt(taxes.length)]);
        if (r.nextInt(4) > 0) d.put("vit_type", vit[r.nextInt(vit.length)]);
        return d;
    }

    private static Db.Deal asSaved(JSONObject o) {
        Db.Deal d = new Db.Deal();
        d.type = o.optString("type");
        d.price = o.optDouble("price");
        d.docFee = o.optDouble("doc_fee");
        d.taxRate = o.optDouble("tax_rate");
        d.titleFees = o.optDouble("title_fees");
        d.serviceContract = o.optDouble("service_contract");
        d.gap = o.optDouble("gap");
        d.otherFees = o.optDouble("other_fees");
        d.tradeAllowance = o.optDouble("trade_allowance");
        d.tradePayoff = o.optDouble("trade_payoff");
        d.cashDown = o.optDouble("cash_down");
        d.apr = o.optDouble("apr");
        d.term = o.optInt("term");
        d.frequency = o.optString("frequency");
        d.targetPayment = o.optDouble("target_payment", 0);
        d.set("inv_tax_rate", o.opt("inv_tax_rate"));
        d.set("tax_status", o.optString("tax_status"));
        d.set("vit_type", o.optString("vit_type"));
        for (String[] f : Finance.FEE_LINES) d.set(f[0], o.optDouble(f[0], 0));
        return d;
    }

    @Test
    public void sameTotalsAsTheWebsite() throws Exception {
        File logic = new File(System.getProperty("logic", System.getProperty("repo", "..") + "/web/js/logic.js"));
        Assume.assumeTrue("no " + logic, logic.exists());
        Random r = new Random(20261227);
        JSONArray deals = new JSONArray();
        for (int i = 0; i < DEALS; i++) deals.put(deal(r));
        File dir = Files.createTempDirectory("parity").toFile(), in = new File(dir, "deals.json"), js = new File(dir, "run.mjs"), copy = new File(dir, "logic.mjs");
        Files.write(in.toPath(), deals.toString().getBytes("UTF-8"));
        Files.copy(logic.toPath(), copy.toPath());
        Files.write(js.toPath(), ("import {readFileSync} from 'fs';import {desk,gross} from './logic.mjs';"
                + "const l=JSON.parse(readFileSync(process.argv[2]));console.log(JSON.stringify(l.map(d=>({...desk(d),front:gross(d,{cost:1000.1,recon:200.2,pack:50}).front}))));").getBytes("UTF-8"));
        Process p;
        try {
            p = new ProcessBuilder("node", js.getPath(), in.getPath()).redirectErrorStream(true).start();
        } catch (java.io.IOException e) {
            Assume.assumeNoException("node isn't installed", e);
            return;
        }
        String out = FakeCloud.read(p.getInputStream());
        assertEquals(out, 0, p.waitFor());
        JSONArray web = new JSONArray(out);
        assertEquals(DEALS, web.length());
        int financed = 0, low = 0, exempt = 0, noVit = 0;
        for (int i = 0; i < DEALS; i++) {
            JSONObject d = deals.getJSONObject(i), w = web.getJSONObject(i);
            Finance.Result x = Finance.desk(Finance.input(d));
            String m = "deal " + i + " " + d + " website " + w;
            assertEquals(m, w.getDouble("salesTax"), x.salesTax, 0);
            assertEquals(m, w.getDouble("inventoryTax"), x.inventoryTax, 0);
            assertEquals(m, w.getDouble("govFees"), Finance.govFees(d), 0);
            assertEquals(m, w.getDouble("totalCashPrice"), x.totalCashPrice, 0);
            assertEquals(m, w.getDouble("totalDown"), x.totalDown, 0);
            assertEquals(m, w.getDouble("negativeEquity"), x.negativeEquity, 0);
            assertEquals(m, w.getDouble("amountFinanced"), x.amountFinanced, 0);
            assertEquals(m, w.getInt("term"), x.term);
            assertEquals(m, w.getDouble("payment"), x.payment, 0);
            assertEquals(m, w.getDouble("lastPayment"), x.lastPayment, 0);
            assertEquals(m, w.getDouble("totalOfPayments"), x.totalOfPayments, 0);
            assertEquals(m, w.getDouble("financeCharge"), x.financeCharge, 0);
            assertEquals(m, w.getDouble("totalSalePrice"), x.totalSalePrice, 0);
            assertEquals(m, w.getBoolean("paymentTooLow"), x.paymentTooLow);
            assertEquals(m, w.getDouble("front"), Finance.r2(d.getDouble("price") + d.getDouble("doc_fee") - 1000.1 - 200.2 - 50), 0);
            if (x.term > 0) financed++;
            if (x.paymentTooLow) low++;
            if (Finance.exempt(d.optString("tax_status")) && d.getDouble("tax_rate") > 0) exempt++;
            if (x.inventoryTax == 0 && d.getDouble("inv_tax_rate") > 0 && d.getDouble("price") > 1000) noVit++;
            // The same deal saved on the phone gives the same numbers.
            Finance.Result saved = Finance.desk(Finance.input(asSaved(d)));
            assertEquals(m, x.totalSalePrice, saved.totalSalePrice, 0);
            assertEquals(m, x.salesTax + x.inventoryTax, saved.salesTax + saved.inventoryTax, 0);
        }
        assertTrue("enough financed deals: " + financed, financed > DEALS / 3);
        assertTrue("some payments too low: " + low, low > 10);
        assertTrue("some without sales or inventory tax: " + exempt + ", " + noVit, exempt > 500 && noVit > 500);
    }
}
