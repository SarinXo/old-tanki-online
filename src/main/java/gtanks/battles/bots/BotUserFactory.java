package gtanks.battles.bots;

import gtanks.users.User;
import gtanks.users.garage.Garage;
import gtanks.utils.RankUtils;

/**
 * Создаёт временного пользователя для серверного бота.
 * Бот не сохраняется в БД и не должен попадать в онлайн-статистику.
 */
public final class BotUserFactory {

    private BotUserFactory() {
    }

    public static User create(String nickname, int rank) {
        User user = new User(nickname, "");
        user.setBot(true);

        int zeroBasedRank = Math.max(0, Math.min(26, rank - 1));
        user.setRang(zeroBasedRank);
        user.setScore(RankUtils.getRankByIndex(zeroBasedRank).min);
        user.setNextScore(RankUtils.getRankByIndex(zeroBasedRank).max + 1);

        Garage garage = BotEquipmentFactory.createGarage(nickname, rank);
        user.setGarage(garage);

        return user;
    }
}
