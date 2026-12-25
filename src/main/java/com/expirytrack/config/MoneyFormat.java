package com.expirytrack.config;

import com.expirytrack.model.Item;
import org.springframework.stereotype.Component;
import java.text.NumberFormat;
import java.util.Locale;

// Used in the pages as ${@money.inr(amount)}
@Component("money")
public class MoneyFormat {
    // 10 -> "10", 2.5 -> "2.5"
    public String qty(Number value) { return Item.num(value == null ? 0 : value.doubleValue()); }

    public String inr(Number value) {
        NumberFormat nf = NumberFormat.getNumberInstance(Locale.forLanguageTag("en-IN"));
        nf.setMinimumFractionDigits(2);
        nf.setMaximumFractionDigits(2);
        return "₹" + nf.format(value == null ? 0 : value.doubleValue());
    }
}
