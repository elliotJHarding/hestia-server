package com.harding.hestia.service.mcp;

import com.harding.hestia.dto.area.AreaDtos.BillInput;
import com.harding.hestia.dto.area.AreaDtos.MeterReadingInput;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.area.BillFrequency;
import com.harding.hestia.entity.area.BillKind;
import com.harding.hestia.entity.area.DateSource;
import com.harding.hestia.entity.area.PaymentMethod;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.BillService;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static com.harding.hestia.service.mcp.AreaTools.AGENT_BASIS;
import static com.harding.hestia.service.mcp.AreaTools.AGENT_DATE_SOURCE;
import static com.harding.hestia.service.mcp.AreaTools.REPLACES_EVERY_FIELD;
import static com.harding.hestia.service.mcp.McpSchemas.*;
import static java.util.Map.entry;

/** The Bills area tools, for the main agent only: the household's bills and meter readings. */
@Component
public class BillTools implements McpToolSet {

    private final BillService bills;
    private final McpTools mcpTools;

    public BillTools(BillService bills, McpTools mcpTools) {
        this.bills = bills;
        this.mcpTools = mcpTools;
    }

    @Override
    public List<SyncToolSpecification> tools(AgentTokenClass tokenClass) {
        if (tokenClass != AgentTokenClass.MAIN) {
            return List.of();
        }
        return List.of(
                mcpTools.read("list_bills",
                        "The household's bills (the Bills area), by kind, with the yearly cost and the state of each. "
                                + "Insurance and car costs are not bills: they are in their own areas.",
                        Map.of(),
                        (household, args) -> bills.list(household)),
                mcpTools.read("list_meter_readings",
                        "The meter readings of an ENERGY or WATER bill, newest first.",
                        Map.of("billId", id("The bill's id from list_bills.")),
                        (household, args) -> bills.readings(household, args.uuid("billId"))),
                mcpTools.record("save_bill",
                        "Adds a bill to the Bills area, or with id, changes one. The change shows in the app at once."
                                + REPLACES_EVERY_FIELD + " With no id and an accountNumber that the household "
                                + "already has, it changes that bill, and the fields you leave out keep their values.",
                        billProperties(), List.of("kind", "name"),
                        (household, args) -> bills.save(household, args.uuid("id"),
                                args.as(BillInput.class, "id", "clear"),
                                args.names("clear", BillService.CLEARABLE_DATES), Actor.AGENT)),
                mcpTools.record("add_meter_reading",
                        "Adds a meter reading from the supplier's email to an ENERGY or WATER bill. It shows as by "
                                + "the provider.",
                        Map.of("billId", id("The bill's id from list_bills."),
                                "readOn", date("The day of the reading."),
                                "electricityKwh", number("ENERGY: the electricity meter, in kWh."),
                                "gasM3", number("ENERGY: the gas meter, in cubic metres. Convert cubic feet: "
                                        + "multiply by 0.0283."),
                                "waterM3", number("WATER: the water meter, in cubic metres."),
                                "supplierEstimate", bool("True when the supplier estimated the reading.")),
                        List.of("billId", "readOn"),
                        (household, args) -> bills.addReading(household, args.uuid("billId"),
                                args.as(MeterReadingInput.class, "billId"), Actor.AGENT)));
    }

    private static Map<String, Object> billProperties() {
        return Map.ofEntries(
                entry("clear", McpSchemas.clear(BillService.CLEARABLE_DATES)),
                entry("id", id("The bill's id from list_bills. Leave out to add a bill.")),
                entry("kind", oneOf("What the bill is for.", BillKind.values())),
                entry("name", string("A short name, like 'Gas and electricity'.")),
                entry("provider", string("Like 'Octopus Energy'.")),
                entry("accountNumber", string("The account number.")),
                entry("amount", number("Each payment now, in pounds.")),
                entry("frequency", oneOf("How often it is paid.", BillFrequency.values())),
                entry("paymentsPerYear", integer("Only when it is not the frequency's: council tax is often 10 "
                        + "monthly payments.")),
                entry("paymentDay", integer("The day of the month it is paid, 1 to 31.")),
                entry("paymentMonth", integer("ANNUAL and QUARTERLY only: the month it is paid, 1 to 12 (for "
                        + "QUARTERLY, the first quarter's).")),
                entry("paymentMethod", oneOf("How it is paid.", PaymentMethod.values())),
                entry("contractEndsOn", date("When a fixed rate or a minimum term ends.")),
                entry("contractEndsOnSource", oneOf(AGENT_DATE_SOURCE, DateSource.EMAIL, DateSource.ESTIMATED)),
                entry("contractEndsOnBasis", string(AGENT_BASIS)),
                entry("newAmount", number("A new price that the provider announced, in pounds for each payment. "
                        + "Keep amount as the price now: Hestia moves newAmount into amount on newAmountFrom.")),
                entry("newAmountFrom", date("The day the new price starts. Required with newAmount.")),
                entry("newAmountBasis", string("The email that announced it, like 'Octopus email, 16 Dec 2026'.")),
                entry("tariff", string("The tariff in one line, like 'Flexible Octopus: 24.50p a kWh, 53.00p a day'.")),
                entry("notes", string("Anything else, at most 2,000 characters.")));
    }
}
