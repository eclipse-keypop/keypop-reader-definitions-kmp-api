/* **************************************************************************************
 * Copyright (c) 2026 Calypso Networks Association https://calypsonet.org/
 *
 * See the NOTICE file(s) distributed with this work for additional information
 * regarding copyright ownership.
 *
 * This program and the accompanying materials are made available under the terms of the
 * MIT License which is available at https://opensource.org/licenses/MIT
 *
 * SPDX-License-Identifier: MIT
 ************************************************************************************** */
package org.eclipse.keypop.reader.definitions

/**
 * [Normative definition -- Terminal Reader Definitions API 1.0, Card
 * Type](https://docs.terminal-api.calypsonet.org/reader-definitions/latest-1.0/#type_CardType)
 *
 * @since 1.0.0
 */
public enum class CardType {
  /**
   * [Normative definition -- Terminal Reader Definitions API 1.0, Card Type, row
   * `ISO_7816_3`](https://docs.terminal-api.calypsonet.org/reader-definitions/latest-1.0/#type_CardType)
   *
   * @since 1.0.0
   */
  ISO_7816_3,
  /**
   * [Normative definition -- Terminal Reader Definitions API 1.0, Card Type, row
   * `ISO_14443_4`](https://docs.terminal-api.calypsonet.org/reader-definitions/latest-1.0/#type_CardType)
   *
   * @since 1.0.0
   */
  ISO_14443_4,
  /**
   * [Normative definition -- Terminal Reader Definitions API 1.0, Card Type, row
   * `ISO_14443_3A_MIFARE_CLASSIC_1K`](https://docs.terminal-api.calypsonet.org/reader-definitions/latest-1.0/#type_CardType)
   *
   * @since 1.0.0
   */
  ISO_14443_3A_MIFARE_CLASSIC_1K,
  /**
   * [Normative definition -- Terminal Reader Definitions API 1.0, Card Type, row
   * `ISO_14443_3A_MIFARE_CLASSIC_4K`](https://docs.terminal-api.calypsonet.org/reader-definitions/latest-1.0/#type_CardType)
   *
   * @since 1.0.0
   */
  ISO_14443_3A_MIFARE_CLASSIC_4K,
  /**
   * [Normative definition -- Terminal Reader Definitions API 1.0, Card Type, row
   * `ISO_14443_3A_MIFARE_ULTRALIGHT`](https://docs.terminal-api.calypsonet.org/reader-definitions/latest-1.0/#type_CardType)
   *
   * @since 1.0.0
   */
  ISO_14443_3A_MIFARE_ULTRALIGHT,
  /**
   * [Normative definition -- Terminal Reader Definitions API 1.0, Card Type, row
   * `ISO_14443_3B_ST25_SRT512`](https://docs.terminal-api.calypsonet.org/reader-definitions/latest-1.0/#type_CardType)
   *
   * @since 1.0.0
   */
  ISO_14443_3B_ST25_SRT512,
  /**
   * [Normative definition -- Terminal Reader Definitions API 1.0, Card Type, row
   * `INNOVATRON_B_PRIME`](https://docs.terminal-api.calypsonet.org/reader-definitions/latest-1.0/#type_CardType)
   *
   * @since 1.0.0
   */
  INNOVATRON_B_PRIME,
  /**
   * [Normative definition -- Terminal Reader Definitions API 1.0, Card Type, row
   * `FELICA`](https://docs.terminal-api.calypsonet.org/reader-definitions/latest-1.0/#type_CardType)
   *
   * @since 1.0.0
   */
  FELICA,
  /**
   * [Normative definition -- Terminal Reader Definitions API 1.0, Card Type, row
   * `ISO_15693`](https://docs.terminal-api.calypsonet.org/reader-definitions/latest-1.0/#type_CardType)
   *
   * @since 1.0.0
   */
  ISO_15693,
  /**
   * [Normative definition -- Terminal Reader Definitions API 1.0, Card Type, row
   * `UNKNOWN`](https://docs.terminal-api.calypsonet.org/reader-definitions/latest-1.0/#type_CardType)
   *
   * @since 1.0.0
   */
  UNKNOWN
}
