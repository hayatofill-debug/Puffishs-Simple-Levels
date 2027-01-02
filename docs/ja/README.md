[English](../en/README.md) | 日本語

# Puffishs Simple Levels

Puffish's Skills に「レベル」の概念を追加するモッドです。
通常は1回だけ取得できるスキルを、同じノードを繰り返し取得してレベルを上げる形にできます。

- 対応バージョン: Minecraft 1.21.3 〜 1.21.11
- 対応ローダー: Fabric / NeoForge
- 前提モッド: Puffish's Skills

## 使い方

このモッド単体ではスキルツリーは追加されません。
Puffish's Skills のデータパック（またはモッド）側の `definitions.json` に、専用の `metadata` を書くことで使えます。

配置場所は通常の Puffish's Skills と同じです。

```text
data/<namespace>/puffish_skills/categories/<category>/definitions.json
data/<namespace>/puffish_skills/categories/<category>/skills.json
```

## レベル付きスキルにする

`definitions.json` の各スキル定義に `metadata` を追加します。

```json
{
  "skills": {
    "health_up": {
      "title": "体力強化",
      "description": "最大体力が1レベルごとに+2される。",
      "icon": {
        "type": "item",
        "data": { "item": "minecraft:apple" }
      },
      "cost": 1,
      "rewards": [
        {
          "type": "attribute",
          "data": {
            "attribute": "minecraft:max_health",
            "operation": "addition",
            "value": 2.0
          }
        }
      ],
      "metadata": {
        "simplelevel": true,
        "max_level": 10
      }
    }
  }
}
```

### metadata の項目

| 項目 | 型 | 必須 | 説明 |
|---|---|---|---|
| `simplelevel` | boolean | はい | `true` でレベル付きスキルになります。文字列 `"true"` / `"simplelevel"` / `"repeatable"` でも可 |
| `max_level` | 数値 / 文字列 | いいえ | 最大レベル。省略時はカテゴリ既定値、それもなければ 1。`"max"` / `"inf"` / `"infinity"` で実質無制限 |
| `refund_mode` | 文字列 | いいえ | `"FINITE"`（既定）または `"INFINITY"`。下記参照 |
| `repeatable` | boolean | いいえ | `true` で無限消費型（Repeatable）になります。下記参照 |

`simplelevel` がない、または `false` のスキルは通常通り1回だけ取得できます。
`max_level` が 0 以下の場合も通常スキルとして扱われます。

なお、`max_level` に `"max"` / `"inf"` / `"infinity"` を指定して無限に取れるスキルにすることは、作者は未確認です。使う場合はご自身で確認してください。

## 報酬の適用

レベルを上げるたびに、`rewards` の属性報酬がそのレベル分だけ積み上がります。
上の例なら Lv10 で最大体力 +20 になります。

対応している `operation` は Puffish's Skills と同じ3種類です。

- `addition`（省略時の既定）: 作者が動作確認済みです。
- `multiply_base`: 作者は未確認です。
- `multiply_total`: 作者は未確認です。

`multiply_base` / `multiply_total` を使う場合は、レベルごとに意図通り積み上がるか、ご自身で確認してください。

属性以外の報酬（アイテム付与など）はレベル連動の対象外です。使う場合は通常スキルに分けることをおすすめします。

## ポイント消費と refund_mode

レベル付きスキルは、取得するたびに `cost` 分のポイントを消費します（省略時 1）。

`refund_mode` は、リセット時に消費したポイントが返却されるかどうかを決めます。取得のたびに `cost` 分のポイントが消費される点はどちらも同じです。

- `FINITE`（既定）: リセット時に、レベル取得で消費したポイントが返却されます。
- `INFINITY`: リセットしてもポイントは返却されません。余ったポイントを吸わせるような無限開放ノード向けです。

`"INFINITE"` / `"FREE"` と書いても `INFINITY` として扱われます。

## Repeatable（無限消費型）

`metadata` に `"repeatable": true` を書くと、そのスキルは無限消費型になります。解放するたびに即時リワード（コマンドなど）が実行され、ノードは自動で再ロックされるため、何度でも購入できます。表示は `Uses n/∞` になります。

```json
"metadata": {
  "repeatable": true
}
```

- 有料・返金なし固定です。`refund_mode` の指定にかかわらず、リセットしても消費ポイントは返りません。
- 属性リワードには非対応です。コマンド・アイテム付与などの1回限りリワード専用です。属性リワードを書いた場合は警告ログが出て、再ロックで取り消されます。
- スキル個別指定のみで、カテゴリ全体の既定値では指定できません。
- 子ノードを付けると前提が崩れるため、末端に置くことをおすすめします。
- この機能は作者未確認です。使う場合はご自身で確認してください。

なお、既存の `simplelevel: "repeatable"` はレベル型の別名であり、無限消費型とは別物です。

## カテゴリ全体の既定値

`definitions.json` のルートに `metadata` を書くと、そのカテゴリ全体の既定値になります。
各スキル側で指定すればそちらが優先されます。

```json
{
  "metadata": {
    "max_level": 5,
    "refund_mode": "FINITE"
  },
  "skills": {
    "...": {}
  }
}
```

## 接続（前提スキル）の扱い

レベル付きスキルに接続している先のスキルは、そのレベル付きスキルが最大レベルに達するまで開放できません。
途中のレベルで先へ進ませたい場合は、接続の組み方で調整してください。

## リセット

Puffish's Skills のリセットを行うと、レベルも初期化され、`FINITE` のスキルで消費したポイントは返却されます。Repeatable の累計回数と消費記録は、返金なしのためリセット後も残ります。

## 既知の問題

- **Fabric（旧ワールド移行時）**: アップデート前のワールドを Fabric で初めて開いたとき、参加時の同期タイミングによりスキルレベルが一時的に `0` と表示されたり、再取得できなかったりすることがあります。リセットコマンドを1回実行すると再同期され、以降は再参加・再読み込みしても保持されます。新規ワールドでは発生しません。

## ライセンス

MIT License

---

最終更新日: 2027-01-03
