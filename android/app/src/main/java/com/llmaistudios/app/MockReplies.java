package com.llmaistudios.app;

/**
 * Canned assistant answers so the UI can be evaluated end to end without a
 * network stack or API key. Replace with a real backend later; nothing else in
 * the screen needs to change.
 */
final class MockReplies {

    private static final String[] REPLIES = {
            "了解です。まず **ゴール** を一文で決めると、そのあとが速いです。\n\n"
                    + "1. 誰が使うか\n"
                    + "2. 何ができたら成功か\n"
                    + "3. 今回やらないこと\n\n"
                    + "この3点を教えてもらえれば、具体的な手順に落とし込みます。",

            "いいですね。たたき台を出します。\n\n"
                    + "**構成案**\n"
                    + "- 課題: 何が面倒なのかを1行で\n"
                    + "- 提案: どう解決するかを1行で\n"
                    + "- 根拠: 数字か事例を1つ\n\n"
                    + "`README.md` にこの3行を置くだけでも、レビューが早くなります。",

            "コードを見る前提で、確認したい点があります。\n\n"
                    + "- 入力はどこから来ますか?\n"
                    + "- 失敗したときの期待動作は?\n"
                    + "- テストはありますか?\n\n"
                    + "この3つが分かると、指摘の精度が上がります。",

            "10個出します。使えそうなものだけ拾ってください。\n\n"
                    + "1. 毎朝の定型作業を1つ自動化\n"
                    + "2. 議事録を3行に要約\n"
                    + "3. 問い合わせ文面のテンプレ化\n"
                    + "4. リリースノートの自動生成\n"
                    + "5. 命名チェックの仕組み化\n\n"
                    + "この中から **1つだけ** 選ぶのがコツです。",

            "承知しました。短くまとめます。\n\n"
                    + "要点は3つです。\n"
                    + "1. 今の状態を数字で把握する\n"
                    + "2. 一番効く1点だけ変える\n"
                    + "3. 2週間後に同じ数字で確認する\n\n"
                    + "詳細が必要なら、どこから掘り下げますか?",
    };

    private int index;

    String next() {
        String reply = REPLIES[index % REPLIES.length];
        index++;
        return reply;
    }

    void reset() {
        index = 0;
    }
}
