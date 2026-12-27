package com.alzu.dealer;

/** A small made-up lot to try the app with. Names, phones and VINs are fake. */
final class Sample {
    private Sample() {}

    static void load(android.content.Context ctx, Db db, Prefs prefs) {
        String t = Fmt.today();
        Db.Vehicle a = car(db, "1HGCM82633A004352", 2003, "Honda", "Accord", "EX", "Sedan", "Silver", 168000, 2100, 450, 4995, Fmt.addDays(t, -12), "in_hand");
        Db.Vehicle b = car(db, "1FTFW1ET9DFC10312", 2013, "Ford", "F-150", "XLT", "Pickup", "White", 142000, 9800, 900, 14995, Fmt.addDays(t, -75), "missing");
        Db.Vehicle c = car(db, "5YJ3E1EA2KF317000", 2019, "Tesla", "Model 3", "", "Sedan", "Black", 61000, 18500, 0, 0, Fmt.addDays(t, -3), "at_dmv");
        Db.Vehicle d = car(db, "2T3ZFREV1JW475930", 2018, "Toyota", "RAV4", "LE", "SUV", "Blue", 88000, 13200, 650, 17995, Fmt.addDays(t, -30), "in_hand");
        Db.Vehicle e = car(db, "3VW2B7AJ7HM296000", 2017, "Volkswagen", "Jetta", "S", "Sedan", "Gray", 99000, 5200, 300, 8495, Fmt.addDays(t, -20), "in_hand");
        // Placeholder pictures, labeled as samples, so the photo screens have something to show.
        Db.Vehicle[] cars = {a, b, c, d, e};
        int[] colors = {0xFF64748B, 0xFF2563EB, 0xFF111827, 0xFF0D9488, 0xFF7C3AED};
        for (int i = 0; i < cars.length; i++) {
            String name = Photos.sample(ctx, colors[i], "Sample photo \u00B7 " + cars[i].year + " " + cars[i].make + " " + cars[i].model);
            if (!name.isEmpty()) db.setPhotos(cars[i].id, name);
            cars[i].photos = name;
        }

        Db.Customer x = person(db, "Sam", "Rivera", "(210) 555-0142", "sam.rivera@example.com", "lead", t, "Wants a truck under $15k, call after 5");
        Db.Customer y = person(db, "Dana", "Lopez", "(210) 555-0187", "", "active", Fmt.addDays(t, -2), "Bring proof of income");
        Db.Customer z = person(db, "Chris", "Nguyen", "(210) 555-0123", "chris.n@example.com", "active", Fmt.addDays(t, 4), "Check if the lender funded");
        person(db, "Alex", "Morgan", "(210) 555-0166", "", "lead", "", "");

        deal(db, y, d, "bhph", "pending", 3000, 2);
        deal(db, z, a, "finance", "in_transit", 1000, 1);
    }

    private static Db.Vehicle car(Db db, String vin, int year, String make, String model, String trim, String body, String color,
                                  int miles, double cost, double recon, double price, String acquired, String title) {
        Db.Vehicle v = new Db.Vehicle();
        v.vin = vin;
        v.year = year;
        v.make = make;
        v.model = model;
        v.trim = trim;
        v.body = body;
        v.color = color;
        v.miles = miles;
        v.cost = cost;
        v.recon = recon;
        v.price = price;
        v.acquired = acquired;
        v.title = title;
        db.save(v);
        return v;
    }

    private static Db.Customer person(Db db, String first, String last, String phone, String email, String status, String followUp, String note) {
        Db.Customer c = new Db.Customer();
        c.first = first;
        c.last = last;
        c.phone = phone;
        c.email = email;
        c.status = status;
        c.followUp = followUp;
        c.followUpNote = note;
        c.city = "San Antonio";
        c.state = "TX";
        c.source = "Sample";
        db.save(c);
        return c;
    }

    private static void deal(Db db, Db.Customer c, Db.Vehicle v, String type, String stage, double down, int weeksAgo) {
        Db.Deal d = new Db.Deal();
        d.customerId = c.id;
        d.vehicleId = v.id;
        d.type = type;
        d.stage = stage;
        d.date = Fmt.addDays(Fmt.today(), -7 * weeksAgo);
        d.price = v.price;
        d.docFee = 150;
        d.taxRate = 6.25;
        d.cashDown = down;
        d.apr = "bhph".equals(type) ? 21 : 12.9;
        d.term = "bhph".equals(type) ? 52 : 48;
        d.frequency = "bhph".equals(type) ? "biweekly" : "monthly";
        d.firstDue = Compliance.firstDue(d.date, d.frequency);
        d.lender = "finance".equals(type) ? "Westlake" : "";
        Finance.Input in = new Finance.Input();
        in.cashPrice = d.price;
        in.docFee = d.docFee;
        in.taxRate = d.taxRate;
        in.cashDown = d.cashDown;
        in.apr = d.apr;
        in.term = d.term;
        in.frequency = d.frequency;
        Finance.Result r = Finance.desk(in);
        d.amountFinanced = r.amountFinanced;
        d.payment = r.payment;
        d.totalSalePrice = r.totalSalePrice;
        d.term = r.term;
        db.save(d);
        v = db.vehicle(v.id);
        v.status = "pending";
        db.save(v);
    }
}
