package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import tg.parcauto.api.agence.catalogue.LogosParDefaut;

import java.sql.PreparedStatement;

/**
 * Pose les logos par defaut sur les operateurs des entreprises deja inscrites
 * qui n'en ont pas encore (un logo choisi par l'entreprise est garde).
 */
public class V101_1__logos_par_defaut_des_operateurs extends BaseJavaMigration {

    private static final String[] CODES = {"MIXX", "MOOV", "XPRESS_CASH", "KEAZ", "CORIS", "RAPID_TRANSFER",
            "WESTERN_UNION", "MONEYGRAM", "RIA", "KORI", "CARTES_XPRESS"};

    @Override
    public void migrate(Context context) throws Exception {
        for (String table : new String[] {"agc_service", "agc_reseau"}) {
            try (PreparedStatement ps = context.getConnection().prepareStatement(
                    "update " + table + " set logo = ? where code = ? and (logo is null or logo = '')")) {
                for (String code : CODES) {
                    String logo = LogosParDefaut.logo(code);
                    if (logo != null) {
                        ps.setString(1, logo);
                        ps.setString(2, code);
                        ps.addBatch();
                    }
                }
                ps.executeBatch();
            }
        }
    }
}
