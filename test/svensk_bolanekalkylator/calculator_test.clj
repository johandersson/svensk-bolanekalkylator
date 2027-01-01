(ns svensk-bolanekalkylator.calculator-test
  (:require [calculator :as calculator]
            [clojure.test :refer [deftest is testing]]))

(def calculation-parameters
  {:down-payment 600000.0
   :interest 4.0
   :monthly-fee 4500.0
   :operating-cost 1200.0
   :annual-income 720000.0
   :tax-low 30.0
   :tax-high 21.0
   :extra-amortization? true})

(defn monthly-cost [purchase-price]
  (let [{:keys [down-payment interest monthly-fee operating-cost annual-income
                tax-low tax-high extra-amortization?]} calculation-parameters]
    (:monthly-payment-after-tax
     (calculator/calculate-loan
      purchase-price down-payment interest monthly-fee operating-cost
      annual-income tax-low tax-high extra-amortization?))))

(defn approximately= [expected actual]
  (< (Math/abs (- expected actual)) 0.01))

(deftest interest-and-tax-reduction-test
  (testing "interest follows the declining balance during the first year"
    (let [result (calculator/calculate-loan
                  1000000.0 0.0 4.0 0.0 0.0 1000000.0
                  30.0 21.0 false)]
      (is (approximately= 3302.78 (:monthly-interest-cost result)))
      (is (approximately= 990.83 (:monthly-tax-reduction result)))))

  (testing "an amortization-free loan keeps interest on the opening balance"
    (let [result (calculator/calculate-loan
                  1000000.0 600000.0 4.0 0.0 0.0 1000000.0
                  30.0 21.0 false)]
      (is (approximately= 1333.33 (:monthly-interest-cost result)))
      (is (approximately= 400.0 (:monthly-tax-reduction result)))))

  (testing "legacy custom percentages cannot override the statutory rates"
    (let [result (calculator/calculate-loan
                  3000000.0 0.0 4.0 0.0 0.0 1000000.0
                  0.0 0.0 false)]
      (is (approximately= 2830.75 (:monthly-tax-reduction result))))))

(deftest tax-reduction-per-borrower-test
  (let [one-borrower (calculator/calculate-loan
                      6000000.0 3000000.0 8.0 0.0 0.0 1000000.0
                      30.0 21.0 false)
        two-borrowers (calculator/calculate-loan
                       6000000.0 3000000.0 8.0 0.0 0.0 1000000.0
                       30.0 21.0 false 2)]
    (testing "the 100,000 kronor threshold applies per borrower"
      (is (approximately= 4950.0 (:monthly-tax-reduction one-borrower)))
      (is (approximately= 5700.0 (:monthly-tax-reduction two-borrowers))))))

(deftest amortization-thresholds-are-strict
  (testing "the 50 and 70 percent loan-to-value thresholds"
    (doseq [[loan expected] [[500000.0 0.0] [500001.0 1.0]
                             [700000.0 1.0] [700001.0 2.0]]]
      (let [result (calculator/calculate-loan
                    1000000.0 (- 1000000.0 loan) 4.0 0.0 0.0 1000000.0
                    30.0 21.0 false)]
        (is (= expected (:basic-amortization-percent result)) (str "loan: " loan)))))
  (testing "extra amortization starts above, not at, 4.5 times annual income"
    (doseq [[income enabled? expected] [[200000.0 true 0.0]
                                        [199999.0 true 1.0]
                                        [199999.0 false 0.0]]]
      (let [result (calculator/calculate-loan
                    1000000.0 100000.0 4.0 0.0 0.0 income
                    30.0 21.0 enabled?)]
        (is (= expected (:extra-amortization-percent result))
            (str "income: " income ", enabled: " enabled?))))))

(deftest interest-and-tax-boundaries
  (testing "interest stops accruing when the declining balance is repaid"
    (is (approximately= 14.0
                        (calculator/annual-interest-on-declining-balance
                         1000.0 0.12 600.0))))
  (testing "the tax reduction changes rate only above each borrower's threshold"
    (doseq [[interest borrowers expected] [[100000.0 1 30000.0]
                                           [100001.0 1 30000.21]
                                           [200000.0 1 51000.0]
                                           [200000.0 2 60000.0]]]
      (is (approximately= expected (calculator/tax-reduction interest borrowers))
          (str "interest: " interest ", borrowers: " borrowers)))))

(deftest maximum-purchase-price-test
  (let [{:keys [down-payment interest monthly-fee operating-cost annual-income
                tax-low tax-high extra-amortization?]} calculation-parameters
        maximum-cost 15000.0
        purchase-price (calculator/maximum-purchase-price
                        maximum-cost down-payment interest monthly-fee
                        operating-cost annual-income tax-low tax-high
                        extra-amortization?)]
    (testing "finds the highest whole-krona purchase price within the limit"
      (is (<= (monthly-cost purchase-price) maximum-cost))
      (is (> (monthly-cost (inc purchase-price)) maximum-cost)))
    (testing "keeps the fixed costs and down payment unchanged"
      (is (>= purchase-price down-payment)))
    (testing "returns nil when fixed monthly costs exceed the limit"
      (is (nil? (calculator/maximum-purchase-price
                 5000.0 down-payment interest monthly-fee operating-cost
                 annual-income tax-low tax-high extra-amortization?))))))

(deftest maximum-price-respects-amortization-step
  (let [cost (fn [price]
               (:monthly-payment-after-tax
                (calculator/calculate-loan
                 price 300000.0 4.0 4000.0 1000.0 1000000.0 30.0 21.0 false)))
        maximum-cost (/ (+ (cost 1000000.0) (cost 1000001.0)) 2.0)
        price (calculator/maximum-purchase-price
               maximum-cost 300000.0 4.0 4000.0 1000.0 1000000.0 30.0 21.0 false)]
    (is (= 1000000.0 price))
    (is (<= (cost price) maximum-cost))
    (is (> (cost (inc price)) maximum-cost))))