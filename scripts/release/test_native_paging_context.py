#!/usr/bin/env python3
"""Run the actual frontend paging setter in a minimal native context fixture.

Linux C++/UBSan only; this unit regression does not replace Android lifecycle
or candidate rendering tests. The function body is read from production source,
not reimplemented. The negative control removes only the null-context guard.
"""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess

FUNCTION = 'void AndroidFrontend::setCandidatePagingMode(const int mode) {'
GUARD = 'if (!activeIC_) return;'
PREAMBLE = r'''
#include <cassert>
#include <iostream>
namespace fcitx {
struct AndroidInputContext {
    int bulk = 0, paged = 0;
    void updateCandidatesBulk() { ++bulk; }
    void updateCandidatesPaged() { ++paged; }
};
struct AndroidFrontend {
    int pagingMode_ = -1;
    AndroidInputContext *activeIC_ = nullptr;
    void setCandidatePagingMode(int mode);
};
'''
MAIN = r'''
}
int main() {
    fcitx::AndroidFrontend f;
    f.setCandidatePagingMode(0); assert(f.pagingMode_ == 0);
    f.setCandidatePagingMode(1); assert(f.pagingMode_ == 1);
    f.setCandidatePagingMode(0); assert(f.pagingMode_ == 0);
    fcitx::AndroidInputContext first;
    f.activeIC_ = &first;
    f.setCandidatePagingMode(0);
    assert(first.bulk == 1 && first.paged == 0 && f.pagingMode_ == 0);
    f.setCandidatePagingMode(1);
    assert(first.bulk == 1 && first.paged == 1 && f.pagingMode_ == 1);
    f.activeIC_ = nullptr;
    for (int i=0; i<1000; ++i) f.setCandidatePagingMode(i % 2);
    assert(first.bulk == 1 && first.paged == 1 && f.pagingMode_ == 1);
    fcitx::AndroidInputContext second;
    f.activeIC_ = &second;
    f.setCandidatePagingMode(0);
    assert(second.bulk == 1 && second.paged == 0 && f.pagingMode_ == 0);
    f.setCandidatePagingMode(1);
    assert(second.bulk == 1 && second.paged == 1 && f.pagingMode_ == 1);
    assert(first.bulk == 1 && first.paged == 1);
    std::cout << "NULL_CONTEXT_MODE_RETAINED_AND_ACTIVE_CONTEXT_UPDATED_PASS\n";
}
'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--compiler', default='c++')
    parser.add_argument('--expect-unguarded', action='store_true')
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=False)
    source = args.source.read_text(encoding='utf-8')
    assert source.count(FUNCTION) == 1
    start = source.index(FUNCTION)
    end = source.index('\n}', start) + 2
    function = source[start:end]
    assert 'pagingMode_ = mode;' in function
    result = dict(regression='R-NATIVE-PAGING-WITHOUT-CONTEXT',
                  source_sha256=hashlib.sha256(args.source.read_bytes()).hexdigest(),
                  function=function, scope='native unit fixture; not Android runtime', runs=[])

    def run(name, body, must_fail):
        src = args.output / (name + '.cpp')
        binary = args.output / name
        src.write_text(PREAMBLE + body + MAIN, encoding='utf-8')
        built = subprocess.run([args.compiler, '-std=c++17', '-O1', '-g',
            '-fsanitize=undefined', '-fno-sanitize-recover=all', str(src), '-o', str(binary)],
            capture_output=True, text=True, timeout=60)
        (args.output / (name + '-build.txt')).write_text(built.stdout + built.stderr, encoding='utf-8')
        assert built.returncode == 0, 'Fixture compilation failed; not a product result'
        done = subprocess.run([str(binary.resolve())], capture_output=True, text=True, timeout=15)
        (args.output / (name + '-run.txt')).write_text(done.stdout + done.stderr, encoding='utf-8')
        expected = (done.returncode != 0 and 'null pointer' in done.stderr) if must_fail else (
            done.returncode == 0 and 'NULL_CONTEXT_MODE_RETAINED_AND_ACTIVE_CONTEXT_UPDATED_PASS' in done.stdout)
        result['runs'].append(dict(name=name, exit_code=done.returncode,
            expected_failure=must_fail, expected_observed=expected))
        assert expected, result['runs'][-1]

    try:
        if args.expect_unguarded:
            assert GUARD not in function
            run('original-red', function, True)
        else:
            assert function.count(GUARD) == 1
            assert function.index(GUARD) > function.index('pagingMode_ = mode;')
            for index in range(3):
                run('positive-' + str(index), function, False)
            run('negative-no-guard', function.replace(GUARD, '', 1), True)
            run('restored', function, False)
        result['status'] = 'pass'
    except Exception as error:
        result.update(status='fail', error=str(error))
        raise
    finally:
        (args.output / 'result.json').write_text(json.dumps(result, indent=2), encoding='utf-8')
        print(json.dumps(result), flush=True)


if __name__ == '__main__':
    main()
