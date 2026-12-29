package com.alzu.dealer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;

/** The official forms as the phone prints them, against the website's. Uses the app's real assets when the build has them. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
public class OfficialFormsTest {
    private final Context c = RuntimeEnvironment.getApplication();
    private Prefs prefs;
    private JSONObject dealer;

    @Before
    public void setUp() throws Exception {
        OfficialForms.app = c;
        try {
            c.getAssets().open("forms/official.json").close();
        } catch (java.io.IOException e) {
            OfficialForms.folder = new File(System.getProperty("repo", ".."), "app/src/main/assets");
        }
        dealer = WebRulesTest.lot();
        prefs = new Prefs(c);
        prefs.fromDealer(dealer);
    }

    /** Every official form, filled in from the same deal, has the same details on the same pages as the website's. */
    @Test
    public void officialFormsPrintWhatTheWebsites() throws Exception {
        try {
            JSONObject person = new JSONObject().put("ctype", "individual").put("first", "Casey").put("middle", "Lee").put("last", "Sample").put("phone", "(210) 555-0101").put("email", "casey@example.test").put("street", "200 Test St").put("city", "San Antonio")
                    .put("county", "Bexar").put("state", "TX").put("zip", "78298").put("dob", "1990-01-05").put("id_type", "dl").put("dl_number", "00000000").put("dl_state", "TX").put("dl_expiry", "2029-01-01");
            JSONObject longest = new JSONObject(person.toString()).put("first", "Maximiliano-Alejandro").put("middle", "Christopher").put("last", "Fernandez de la Santísima Trinidad").put("street", "98765 West Loop 1604 North Access Road, Apartment 1204").put("state", "OK").put("id_type", "passport");
            JSONObject firm = new JSONObject(person.toString()).put("ctype", "business").put("company", "Example Autos Inc").put("ein", "00-0000000").put("gdn", "P999999").put("dl_number", "11111111");
            JSONObject car = new JSONObject().put("stock", "T4").put("vin", "1FTFW1ET9DFC10312").put("year", 2016).put("make", "Mercedes-Benz").put("model", "Sprinter 2500").put("trim", "LX").put("body", "Cargo van").put("color", "Blue").put("miles", 61234)
                    .put("cost", 8000).put("acquired", "2026-10-01").put("seller_name", "Taylor Seller").put("warranty", "as_is");
            JSONArray in = new JSONArray();
            in.put(new JSONObject().put("d", WebRulesTest.trade(WebRulesTest.sale("bhph")).put("trade_allowance", 1000).put("trade_payoff", 1800).put("trade_plate", "TST0001").put("tax_status", "deferred")).put("c", person).put("v", car).put("co", true));
            in.put(new JSONObject().put("d", WebRulesTest.trade(WebRulesTest.sale("finance")).put("trade_allowance", 3000).put("trade_payoff", 0).put("lender", "Example Credit Union").put("lender_address", "1 Bank St, Austin, TX 78799")).put("c", longest)
                    .put("v", new JSONObject(car.toString()).put("warranty", "implied").put("source", "repo").put("repo_deal", "x1")).put("co", false));
            in.put(new JSONObject().put("d", WebRulesTest.sale("wholesale").put("tax_status", "resale")).put("c", firm).put("v", car).put("co", false));
            JSONArray web = new JSONArray(WebRulesTest.node("const D=" + dealer + ";const text=h=>h.replace(/<[^>]*>/g,'').replace(/&#39;/g,\"'\").replace(/&quot;/g,'\"').replace(/&lt;/g,'<').replace(/&gt;/g,'>').replace(/&amp;/g,'&');\n"
                    + "console.log(JSON.stringify(IN.map(o=>{const x=FM.context({deal:o.d,vehicle:o.v,customer:o.c,cobuyer:o.co?{...o.c,first:'Riley'}:null,dealer:D});"
                    + "return Object.fromEntries(Object.keys(FM.OFFICIAL).filter(k=>!FM.OFFICIAL[k].report).map(k=>[k,FM.build(k,x).split('<section').slice(1).map(h=>({x:(h.match(/pf-x\"/g)||[]).length,t:[...h.matchAll(/<div class=\"pf-ov\"[^>]*>(.*?)<\\/div>/g)].map(m=>text(m[1]))}))]))})))", in));
            StringBuilder bad = new StringBuilder();
            int checked = 0;
            for (int i = 0; i < in.length(); i++) {
                JSONObject o = in.getJSONObject(i), cu = o.getJSONObject("c"), ca = o.getJSONObject("v"), w = web.getJSONObject(i);
                Db.Vehicle v = new Db.Vehicle();
                v.stock = "T4";
                v.vin = ca.getString("vin");
                v.year = 2016;
                v.make = ca.getString("make");
                v.model = ca.getString("model");
                v.trim = "LX";
                v.body = ca.getString("body");
                v.color = "Blue";
                v.miles = 61234;
                v.cost = 8000;
                v.acquired = "2026-10-01";
                v.sellerName = "Taylor Seller";
                v.warranty = ca.getString("warranty");
                v.set("repo_deal", ca.optString("repo_deal"));
                Docs.Data x = new Docs.Data(WebRulesTest.deal(o.getJSONObject("d")), v, WebRulesTest.person(cu), prefs);
                if (o.getBoolean("co")) x.co = WebRulesTest.person(new JSONObject(cu.toString()).put("first", "Riley"));
                assertEquals(w.length(), OfficialForms.keys().size());
                for (String k : OfficialForms.keys()) {
                    com.tom_roush.pdfbox.pdmodel.PDDocument pdf = OfficialForms.fill(c, k, x, false);
                    if (System.getProperty("out") != null) pdf.save(new File(System.getProperty("out"), k + "-" + i + ".pdf"));
                    JSONArray pages = w.getJSONArray(k);
                    if (pages.length() != pdf.getNumberOfPages()) bad.append(i).append(' ').append(k).append(": ").append(pdf.getNumberOfPages()).append(" pages, not ").append(pages.length()).append('\n');
                    for (int n = 0; n < Math.min(pages.length(), pdf.getNumberOfPages()); n++) {
                        com.tom_roush.pdfbox.text.PDFTextStripper st = new com.tom_roush.pdfbox.text.PDFTextStripper();
                        st.setStartPage(n + 1);
                        st.setEndPage(n + 1);
                        String phone = st.getText(pdf).replaceAll("\\s+", "");
                        JSONArray t = pages.getJSONObject(n).getJSONArray("t");
                        for (int j = 0; j < t.length(); j++, checked++) {
                            String want = t.getString(j).replaceAll("\\s+", "");
                            if (!phone.contains(want)) bad.append(i).append(' ').append(k).append(" page ").append(n + 1).append(": ").append(t.getString(j)).append('\n');
                        }
                    }
                    pdf.close();
                    // And nothing more than the website: the same number of details and marks.
                    int texts = 0, marks = 0, phoneTexts = 0, phoneMarks = 0;
                    for (int n = 0; n < pages.length(); n++) {
                        texts += pages.getJSONObject(n).getJSONArray("t").length();
                        marks += pages.getJSONObject(n).getInt("x");
                    }
                    int[] both = OfficialForms.count(c, k, x);
                    phoneTexts = both[0];
                    phoneMarks = both[1];
                    if (texts != phoneTexts || marks != phoneMarks) bad.append(i).append(' ').append(k).append(": ").append(phoneTexts).append(" details and ").append(phoneMarks).append(" marks, the website has ").append(texts).append(" and ").append(marks).append('\n');
                }
            }
            assertEquals("", bad.toString());
            assertTrue(checked + " checked", checked > 1500);
        } finally {
            OfficialForms.folder = null;
        }
    }
}
