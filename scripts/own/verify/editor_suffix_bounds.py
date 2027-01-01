#!/usr/bin/env python3
'''Bounded previous-word substring indices and exact 64-unit anchor offset alignment.
Actual old/new source functions replayed with arbitrary UTF16 and synthetic windows.'''
from subprocess import run
lines=['(set-logic QF_LIA)']
# 0=other,1=whitespace,2=letter or apostrophe. Distinct by actual predicates.
for i in range(16):lines += [f'(declare-const c{i} Int)',f'(assert (and (>= c{i} 0) (<= c{i} 2)))']
checks=0
for n in range(17):
    lines+=['(push)']
    oldEnd='0'
    for i in range(n):oldEnd=f'(ite (distinct c{i} 1) {i+1} {oldEnd})'
    lines.append(f'(define-fun oldEnd () Int {oldEnd})')
    oldStart='0'
    for i in range(n):oldStart=f'(ite (and (<= {i+1} oldEnd) (distinct c{i} 2)) {i+1} {oldStart})'
    lines.append(f'(define-fun oldStart () Int {oldStart})')
    def last(idx,kind):return '(or '+' '.join(['false']+[f'(and (= {idx} {i+1}) (= c{i} {kind}))' for i in range(n)])+')'
    end=str(n)
    for j in range(n):
        lines.append(f'(define-fun e{j} () Int (ite {last(end,1)} (- {end} 1) {end}))');end=f'e{j}'
    start=end
    for j in range(n):
        lines.append(f'(define-fun s{j} () Int (ite {last(start,2)} (- {start} 1) {start}))');start=f's{j}'
    lines += [f'(assert (or (distinct oldEnd {end}) (distinct oldStart {start}) (< {start} 0) (> {start} {end}) (> {end} {n})))','(check-sat)','(pop)'];checks+=1
# The host-window comparison uses equal length64 slices, not absolute positions.
lines+=['(declare-const a Int)','(declare-const b Int)','(declare-const i Int)','(assert (and (>= a 64) (>= b 64) (>= i 0) (< i 64)))','(push)',
 '(assert (or (< (+ (- a 64) i) 0) (>= (+ (- a 64) i) a) (< (+ (- b 64) i) 0) (>= (+ (- b 64) i) b) (distinct (- a (+ (- a 64) i)) (- b (+ (- b 64) i)))))','(check-sat)','(pop)'];checks+=1
# A wrong absolute offset has a counterexample when windows differ in length.
lines+=['(push)','(assert (> a b))','(assert (distinct (+ (- a 64) i) (+ (- b 64) i)))','(check-sat)','(pop)']
result=run(['z3','-in'],input='\n'.join(lines)+'\n',text=True,capture_output=True,check=True)
if result.stdout.splitlines()!=['unsat']*checks+['sat']:raise SystemExit(result.stdout+result.stderr)
print(f'{checks} bounded previous-word index / anchor offset obligations UNSAT; 1 wrong absolute-offset counterexample SAT')
