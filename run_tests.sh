#!/bin/bash
# 전체 컴파일 후 테스트를 모두 실행한다. 하나라도 실패하면 종료 코드 1.
# 사용: bash run_tests.sh   (JDK 17 이상)
cd "$(dirname "$0")" || exit 1
rm -rf out_test
mkdir out_test
if ! javac --release 17 -encoding UTF-8 -d out_test $(find src -name '*.java'); then
    echo "컴파일 실패"
    rm -rf out_test
    exit 1
fi

fail=0
for t in $(grep -rl "static void main" src/test --include='*Test.java' | sed -e 's#^src/test/java/##' -e 's#\.java$##' -e 's#/#.#g' | sort); do
    echo "=== $t"
    output=$(java -cp out_test "$t" 2>&1)
    status=$?
    echo "$output" | tail -1
    if [ "$status" -ne 0 ]; then
        fail=1
    fi
done
rm -rf out_test
if [ "$fail" -ne 0 ]; then
    echo "실패한 테스트가 있습니다."
    exit 1
fi
echo "모든 테스트 통과"
