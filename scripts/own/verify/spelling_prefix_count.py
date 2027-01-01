#!/usr/bin/env python3
'''Bounded common prefix length equivalence for letter-only Char strings.
The production guard rejects surrogate units, so Kotlin's surrogate-pair
boundary adjustment does not apply. Actual full search replay supplies concrete
Unicode and output checks.'''
from subprocess import run
lines=['(set-logic QF_LIA)']
for i in range(24):lines.append(f'(declare-const e{i} Bool)')
checks=0
for n in range(25):
    lines+=['(push)']
    # Old commonPrefixWith length: first nonmatching position or end.
    old=str(n)
    for i in reversed(range(n)):old=f'(ite e{i} {old} {i})'
    # New loop advances only while every preceding index matched.
    new='0'
    for i in range(n):
        lines.append(f'(define-fun p{i} () Int (ite (and (= {new} {i}) e{i}) {i+1} {new}))');new=f'p{i}'
    lines += [f'(assert (or (distinct {old} {new}) (< {new} 0) (> {new} {n})))','(check-sat)','(pop)'];checks+=1
lines+=['(push)','(assert e0)','(assert (not e1))','(assert e2)','(assert (distinct 1 (+ (ite e0 1 0) (ite e1 1 0) (ite e2 1 0))))','(check-sat)','(pop)']
result=run(['z3','-in'],input='\n'.join(lines)+'\n',text=True,capture_output=True,check=True)
if result.stdout.splitlines()!=['unsat']*checks+['sat']:raise SystemExit(result.stdout+result.stderr)
print(f'{checks} bounded common-prefix index obligations UNSAT; 1 wrong total-match counterexample SAT')
